package com.rbac.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.rbac.common.api.OptionQuery;
import com.rbac.common.api.OptionVO;
import com.rbac.common.api.PageBounds;
import com.rbac.common.api.PageResult;
import com.rbac.common.audit.AuditTrail;
import com.rbac.common.audit.Audited;
import com.rbac.common.error.BizCode;
import com.rbac.common.exception.BizException;
import com.rbac.common.security.AdminGuardLock;
import com.rbac.common.security.CurrentUser;
import com.rbac.common.security.SessionIssuer;
import com.rbac.common.security.SessionRevoker;
import com.rbac.common.web.ClientAddress;
import com.rbac.convert.UserConverter;
import com.rbac.entity.rbac.PermissionCodes;
import com.rbac.entity.rbac.RoleCodes;
import com.rbac.entity.rbac.SysRole;
import com.rbac.entity.user.SysUser;
import com.rbac.entity.user.UserStatus;
import com.rbac.entity.user.dto.CreateUserRequest;
import com.rbac.entity.user.dto.LoginRequest;
import com.rbac.entity.user.dto.ResetPasswordRequest;
import com.rbac.entity.user.dto.UpdateUserRequest;
import com.rbac.entity.user.vo.LoginVO;
import com.rbac.entity.user.vo.UserInfoVO;
import com.rbac.mapper.SysRoleMapper;
import com.rbac.mapper.SysRolePermissionMapper;
import com.rbac.mapper.SysUserMapper;
import com.rbac.mapper.SysUserRoleMapper;
import com.rbac.mapper.projection.UserPermissionCode;
import com.rbac.mapper.projection.UserRoleCode;
import com.rbac.service.PermissionService;
import com.rbac.service.RbacAuthorities;
import com.rbac.service.UserService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class UserServiceImpl extends ServiceImpl<SysUserMapper, SysUser> implements UserService {

    private final PasswordEncoder passwordEncoder;
    private final UserConverter userConverter;
    private final LoginThrottle loginThrottle;
    private final SysRoleMapper roleMapper;
    private final SysRolePermissionMapper rolePermissionMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final RbacAuthorities rbacAuthorities;
    private final PermissionService permissionService;
    private final CurrentUser currentUser;
    private final SessionIssuer sessionIssuer;
    private final SessionRevoker sessionRevoker;
    private final AdminGuardLock adminGuardLock;
    private final Clock clock;
    /** Compared against when the account is unknown or disabled, so both cases cost one BCrypt call. */
    private final String dummyPasswordHash;

    public UserServiceImpl(PasswordEncoder passwordEncoder, UserConverter userConverter,
                           StringRedisTemplate redis, SysRoleMapper roleMapper,
                           SysRolePermissionMapper rolePermissionMapper,
                           SysUserRoleMapper userRoleMapper, RbacAuthorities rbacAuthorities,
                           PermissionService permissionService,
                           CurrentUser currentUser, SessionIssuer sessionIssuer,
                           SessionRevoker sessionRevoker, AdminGuardLock adminGuardLock,
                           Clock clock, LoginThrottlePolicy loginThrottlePolicy) {
        this.passwordEncoder = passwordEncoder;
        this.userConverter = userConverter;
        this.loginThrottle = new LoginThrottle(redis, loginThrottlePolicy);
        this.roleMapper = roleMapper;
        this.rolePermissionMapper = rolePermissionMapper;
        this.userRoleMapper = userRoleMapper;
        this.rbacAuthorities = rbacAuthorities;
        this.permissionService = permissionService;
        this.currentUser = currentUser;
        this.sessionIssuer = sessionIssuer;
        this.sessionRevoker = sessionRevoker;
        this.adminGuardLock = adminGuardLock;
        this.clock = clock;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Override
    public LoginVO login(LoginRequest request) {
        // An over-long password cannot belong to any account (create and reset cap it too), and
        // BCrypt silently ignores bytes past 72, so reject it instead of comparing a prefix.
        checkPasswordBytes(request.password());
        String username = normalize(request.username());
        String clientAddress = ClientAddress.current();
        // Refuses early — before the ~200ms BCrypt comparison — when either bucket is at its
        // ceiling. A refusal is audited by GlobalExceptionHandler from the code carried here.
        loginThrottle.check(username, clientAddress);

        SysUser user = lambdaQuery().eq(SysUser::getUsername, username).one();
        boolean enabled = user != null && user.getStatus() == UserStatus.ENABLED;
        // Always run one BCrypt comparison, even for an unknown or disabled account: returning
        // earlier would answer in ~1ms instead of the ~200ms a real check costs, which tells an
        // attacker whether the username exists.
        boolean passwordMatches = passwordEncoder.matches(request.password(),
                enabled ? user.getPasswordHash() : dummyPasswordHash);
        if (!enabled || !passwordMatches) {
            // Only a failure is counted, so there is nothing to give back on success.
            // The audit event names the outcome; the reason (unknown / disabled / wrong password)
            // is deliberately not part of the response, so it must not be inferred from timing.
            loginThrottle.onFailure(username, clientAddress);
            throw new BizException(BizCode.BAD_CREDENTIALS);
        }

        // Clears the account bucket; the client bucket keeps the failures of everyone else behind
        // the same address, so a caller cannot reset it by logging in.
        loginThrottle.onSuccess(username);
        SessionIssuer.IssuedToken token = sessionIssuer.login(user.getId());
        return new LoginVO(token.tokenValue(), token.timeoutSeconds());
    }

    @Override
    public UserInfoVO me() {
        Long id = currentUser.id();
        SysUser user = getById(id);
        // A disabled account must not get a profile back even when its session survived (the
        // revoke on disable can fail, and a row can be disabled directly in the database).
        if (user == null || user.getStatus() != UserStatus.ENABLED) {
            throw new BizException(BizCode.SESSION_INVALID);
        }
        // Active roles only: a role that is disabled grants nothing, and vben uses this list for
        // its role based checks, so it must agree with what the interceptor enforces.
        List<String> roles = rbacAuthorities.roleCodes(id);
        roles = roles == null ? List.of() : roles;
        String realName = StringUtils.hasText(user.getNickname())
                ? user.getNickname()
                : user.getUsername();
        return new UserInfoVO(user.getId(), user.getUsername(), realName, null, roles,
                permissionService.homePathFor(id));
    }

    @Override
    public SysUser get(Long id) {
        SysUser user = getById(id);
        if (user == null) {
            throw new BizException(BizCode.USER_NOT_FOUND);
        }
        return withRoleCodes(user);
    }

    @Override
    public PageResult<SysUser> listPage(long page, long size, String keyword) {
        PageBounds bounds = PageBounds.of(page, size);
        Page<SysUser> result = page(
                new Page<>(bounds.page(), bounds.size()),
                Wrappers.<SysUser>lambdaQuery()
                        .and(StringUtils.hasText(keyword), q -> q
                                .apply("LOWER(username) LIKE LOWER({0}) OR LOWER(nickname) LIKE LOWER({0})",
                                        OptionQuery.pattern(keyword)))
                        .orderByDesc(SysUser::getCreatedAt)
                        // Tiebreaker: rows created in the same millisecond have no stable order in
                        // the database, so LIMIT/OFFSET paging could show one twice and skip
                        // another.
                        .orderByDesc(SysUser::getId));
        List<SysUser> records = result.getRecords();
        if (!records.isEmpty()) {
            List<Long> ids = records.stream().map(SysUser::getId).toList();
            Map<Long, List<String>> rolesByUser = userRoleMapper
                    .selectRoleCodesByUserIds(ids)
                    .stream()
                    .collect(Collectors.groupingBy(UserRoleCode::getUserId,
                            Collectors.mapping(UserRoleCode::getCode, Collectors.toList())));
            Map<Long, List<String>> permissionsByUser = userRoleMapper
                    .selectPermissionCodesByUserIds(ids)
                    .stream()
                    .collect(Collectors.groupingBy(UserPermissionCode::getUserId,
                            Collectors.mapping(UserPermissionCode::getCode, Collectors.toList())));

            List<String> callerPermissions = currentUser.permissionCodes();
            boolean callerIsAdmin = callerPermissions.contains(PermissionCodes.ALL_WILDCARD);

            // Row-level, not session-level: `user:write` says the caller may use the module, not
            // that it may edit this particular account.
            records.forEach(user -> {
                List<String> roleCodes = rolesByUser.getOrDefault(user.getId(), List.of());
                user.setRoleCodes(roleCodes);
                user.setManageable(PrivilegeGuards.canManageUser(callerIsAdmin,
                        roleCodes.contains(RoleCodes.ADMIN), callerPermissions,
                        permissionsByUser.getOrDefault(user.getId(), List.of())));
            });
        }
        return new PageResult<>(
                records,
                result.getTotal(),
                result.getCurrent(),
                result.getSize(),
                result.getPages());
    }

    @Override
    public List<OptionVO> listOptions(String keyword, int limit, List<Long> ids) {
        if (ids != null) {
            List<Long> distinct = OptionQuery.distinctIds(ids);
            if (distinct.isEmpty()) {
                return List.of();
            }
            return baseMapper.selectOptionsByIds(distinct).stream()
                    .map(UserServiceImpl::toOption)
                    .toList();
        }
        return baseMapper.selectOptions(OptionQuery.pattern(keyword), OptionQuery.limit(limit)).stream()
                .map(UserServiceImpl::toOption)
                .toList();
    }

    @Override
    @Transactional
    @Audited(action = "user.create", targetType = "user", targetIdFromResult = true)
    public SysUser create(CreateUserRequest request) {
        String username = normalize(request.username());
        if (username == null || username.isBlank()) {
            throw new BizException(BizCode.USERNAME_REQUIRED);
        }
        if (count(Wrappers.<SysUser>lambdaQuery().eq(SysUser::getUsername, username)) > 0) {
            throw new BizException(BizCode.USERNAME_TAKEN);
        }
        checkPasswordBytes(request.password());

        List<String> effectiveCodes = request.roleCodes() == null
                ? List.of(RoleCodes.USER)
                : request.roleCodes();
        if (effectiveCodes.contains(RoleCodes.ADMIN)) {
            PrivilegeGuards.checkCanGrantAdmin(callerIsAdmin(), effectiveCodes);
        }
        List<Long> roleIds = resolveRoleIds(effectiveCodes);
        checkCanAssignRoles(roleIds);

        SysUser user = userConverter.toEntity(request, username,
                passwordEncoder.encode(request.password()), OffsetDateTime.now(clock));
        try {
            save(user);
        } catch (DuplicateKeyException e) {
            throw new BizException(BizCode.USERNAME_TAKEN);
        }
        roleIds.forEach(roleId -> userRoleMapper.insert(user.getId(), roleId));
        return get(user.getId());
    }

    @Override
    @Transactional
    @Audited(action = "user.update", targetType = "user", recordChanges = true)
    public SysUser update(Long id, UpdateUserRequest request) {
        // First statement: the admin-count invariant is a property of a set of rows, and this
        // transaction may change that set. See AdminGuardLock.
        adminGuardLock.acquire();

        SysUser user = get(id);

        List<String> assignedRoles = user.getRoleCodes();
        List<String> activeRoles = userRoleMapper.selectActiveRoleCodes(id);
        List<String> newCodes = request.roleCodes() != null ? request.roleCodes() : assignedRoles;
        boolean roleChange = request.roleCodes() != null
                && !new HashSet<>(newCodes).equals(new HashSet<>(assignedRoles));
        UserStatus effectiveStatus = request.status() != null ? request.status() : user.getStatus();
        boolean wasActiveAdmin = user.getStatus() == UserStatus.ENABLED
                && activeRoles.contains(RoleCodes.ADMIN);
        boolean staysActiveAdmin = effectiveStatus == UserStatus.ENABLED
                && newCodes.contains(RoleCodes.ADMIN);
        boolean disabling = effectiveStatus == UserStatus.DISABLED
                && user.getStatus() != UserStatus.DISABLED;

        if (assignedRoles.contains(RoleCodes.ADMIN)
                || (request.roleCodes() != null && request.roleCodes().contains(RoleCodes.ADMIN))) {
            boolean callerIsAdmin = callerIsAdmin();
            PrivilegeGuards.checkCanModifyAdmin(callerIsAdmin, assignedRoles.contains(RoleCodes.ADMIN));
            PrivilegeGuards.checkCanGrantAdmin(callerIsAdmin, request.roleCodes());
        }
        checkCanModifyTargets(List.of(id));
        // Resolve first: an unknown role code should answer 400 even when the same request
        // would also remove the last admin, which the guard would otherwise report as 403.
        List<Long> roleIds = request.roleCodes() == null ? null : resolveRoleIds(request.roleCodes());
        checkCanAssignRoles(roleIds);

        UserGuards.checkUpdate(user.getId(), currentUser.id(), wasActiveAdmin,
                staysActiveAdmin, roleChange, disabling, this::countActiveAdmins);

        // Only a field the request actually carried can have changed. Recording a null request
        // value would claim the column was cleared, which is the opposite of "not sent".
        if (request.nickname() != null) {
            AuditTrail.change("nickname", user.getNickname(), userConverter.trim(request.nickname()));
        }
        if (request.status() != null) {
            AuditTrail.change("status", user.getStatus(), request.status());
        }
        if (request.roleCodes() != null) {
            // Sorted, so submitting the same set in another order is not recorded as a change.
            AuditTrail.change("roles", assignedRoles,
                    request.roleCodes().stream().distinct().sorted().toList());
        }

        userConverter.applyUpdate(request, user, OffsetDateTime.now(clock));
        // Write only the fields that were sent: writing the whole row back would undo a concurrent
        // password reset or delete, because those changes happened after this row was read.
        boolean updated = lambdaUpdate()
                .eq(SysUser::getId, id)
                .set(request.nickname() != null, SysUser::getNickname, user.getNickname())
                .set(request.status() != null, SysUser::getStatus, user.getStatus())
                .set(SysUser::getUpdatedAt, user.getUpdatedAt())
                .update();
        if (!updated) {
            throw new BizException(BizCode.USER_NOT_FOUND);
        }
        if (roleIds != null) {
            replaceRoles(id, roleIds);
        }

        if (disabling) {
            sessionRevoker.revokeAll(id);
        }
        return get(id);
    }

    @Override
    @Transactional
    @Audited(action = "user.delete", targetType = "user")
    public void delete(Long id) {
        batchDeleteInternal(List.of(id));
    }

    @Override
    @Transactional
    @Audited(action = "user.batch-delete", targetType = "user", targetIdParam = "ids",
            recordChanges = true)
    public void batchDelete(List<Long> ids) {
        batchDeleteInternal(ids);
    }

    private void batchDeleteInternal(List<Long> ids) {
        adminGuardLock.acquire();

        List<Long> distinct = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (distinct.isEmpty() || distinct.size() > 100) {
            throw new BizException(BizCode.IDS_OUT_OF_RANGE);
        }
        // A delete that matches nothing is a client error, not a success: it hides a stale id and
        // makes the batch endpoint disagree with the single one (role delete answers 404).
        Set<Long> found = listByIds(distinct).stream().map(SysUser::getId).collect(Collectors.toSet());
        if (found.size() != distinct.size()) {
            throw new BizException(BizCode.USER_NOT_FOUND, "User not found: "
                    + distinct.stream().filter(id -> !found.contains(id)).toList());
        }

        Long me = currentUser.id();
        boolean deletingSelf = distinct.contains(me);
        long deletingAdmins = userRoleMapper.selectActiveAdminUserIds(distinct).size();
        boolean deletingAnyAdmin = userRoleMapper.selectRoleCodesByUserIds(distinct).stream()
                .anyMatch(row -> RoleCodes.ADMIN.equals(row.getCode()));
        if (deletingAnyAdmin) {
            // A disabled admin still has the role; deleting it is still an admin operation.
            PrivilegeGuards.checkCanModifyAdmin(callerIsAdmin(), true);
        }
        checkCanModifyTargets(distinct);
        UserGuards.checkDelete(deletingSelf, deletingAdmins, this::countActiveAdmins);

        removeByIds(distinct);
        // The ids are also the target, but a batch of up to 100 of them can overflow
        // target_id (VARCHAR(128)) and would be truncated there. Recording the list in the detail
        // keeps the evidence complete. delete(Long id) has recordChanges = false, so the audit
        // aspect drains this entry without changing user.delete's detail.
        AuditTrail.change("ids", "active", distinct.stream()
                .map(String::valueOf)
                .collect(Collectors.joining(",")));
        distinct.forEach(userRoleMapper::deleteByUserId);
        distinct.forEach(sessionRevoker::revokeAll);
    }

    @Override
    @Transactional
    @Audited(action = "user.reset-password", targetType = "user")
    public void resetPassword(Long id, ResetPasswordRequest request) {
        SysUser target = getById(id);
        if (target == null) {
            throw new BizException(BizCode.USER_NOT_FOUND);
        }
        List<String> targetRoles = userRoleMapper.selectRoleCodes(id);
        if (targetRoles.contains(RoleCodes.ADMIN)) {
            // Even a disabled account keeps the role; enabling it later would restore admin power.
            PrivilegeGuards.checkCanModifyAdmin(callerIsAdmin(), true);
        }
        checkCanModifyTargets(List.of(id));

        checkPasswordBytes(request.newPassword());
        boolean updated = lambdaUpdate()
                .eq(SysUser::getId, id)
                .set(SysUser::getPasswordHash, passwordEncoder.encode(request.newPassword()))
                .set(SysUser::getUpdatedAt, OffsetDateTime.now(clock))
                .update();
        if (!updated) {
            throw new BizException(BizCode.USER_NOT_FOUND);
        }
        sessionRevoker.revokeAll(id);
    }

    private SysUser withRoleCodes(SysUser user) {
        user.setRoleCodes(userRoleMapper.selectRoleCodes(user.getId()));
        return user;
    }

    /** A nickname is optional; when it is blank the username is the only usable label. */
    private static OptionVO toOption(SysUser user) {
        String nickname = user.getNickname() == null ? "" : user.getNickname().trim();
        return new OptionVO(
                user.getId(),
                nickname.isEmpty() ? user.getUsername() : nickname,
                nickname.isEmpty() ? null : user.getUsername(),
                user.getStatus() == UserStatus.DISABLED,
                null);
    }

    /**
     * Maps role codes from the request to ids of existing roles. Null means "not supplied"
     * and stays null; an empty list means "no roles" and resolves to no ids. A disabled role
     * is accepted: it grants nothing until enabled, and a user that still holds one can be
     * submitted back unchanged.
     */
    private List<Long> resolveRoleIds(List<String> codes) {
        if (codes == null) {
            return null;
        }
        List<String> distinct = codes.stream().distinct().toList();
        if (distinct.isEmpty()) {
            return List.of();
        }
        List<SysRole> roles = roleMapper.selectList(Wrappers.<SysRole>lambdaQuery()
                .in(SysRole::getCode, distinct)
                // Share-lock the rows until the link insert commits: a concurrent role delete
                // waits here, then re-reads the assignment count and refuses to delete.
                .last("FOR SHARE"));
        if (roles.size() != distinct.size()) {
            Set<String> found = roles.stream().map(SysRole::getCode).collect(Collectors.toSet());
            String missing = distinct.stream()
                    .filter(code -> !found.contains(code))
                    .map(String::valueOf)
                    .sorted()
                    .collect(Collectors.joining(", "));
            throw new BizException(BizCode.UNKNOWN_ROLE, "Unknown role: " + missing);
        }
        return roles.stream().map(SysRole::getId).toList();
    }

    private void replaceRoles(Long userId, List<Long> roleIds) {
        userRoleMapper.deleteByUserId(userId);
        roleIds.forEach(roleId -> userRoleMapper.insert(userId, roleId));
    }

    /**
     * Counts enabled admins. The caller must hold {@link AdminGuardLock}: without it two
     * concurrent requests can each see two admins and then remove one, leaving no admin at all —
     * a state the API can never recover from.
     */
    private long countActiveAdmins() {
        return userRoleMapper.selectAllActiveAdminUserIds().size();
    }

    private boolean callerIsAdmin() {
        return currentUser.isAdmin();
    }

    /**
     * Stops a delegated user manager from taking over (or deleting) an account that carries
     * permissions the manager lacks. The role sets are read as assigned, not as currently
     * granting: a disabled account or role can be enabled later, so it still counts here.
     */
    private void checkCanModifyTargets(Collection<Long> targetIds) {
        Set<Long> targetRoleIds = new HashSet<>();
        targetIds.forEach(targetId -> targetRoleIds.addAll(userRoleMapper.selectRoleIds(targetId)));
        if (targetRoleIds.isEmpty()) {
            return;
        }
        List<String> targetPermissions =
                rolePermissionMapper.selectPermissionCodesByRoleIds(targetRoleIds);
        if (targetPermissions.isEmpty()) {
            return;
        }
        List<String> callerPermissions = currentUser.permissionCodes();
        PrivilegeGuards.checkCanModifyTarget(
                callerPermissions.contains(PermissionCodes.ALL_WILDCARD),
                callerPermissions,
                targetPermissions);
    }

    /**
     * Prevents a delegated user manager from assigning a role that carries permission codes the
     * manager does not hold. ADMIN is handled separately: its permissions are the wildcard and
     * never appear in sys_role_permission, so a code subset test cannot see them.
     */
    private void checkCanAssignRoles(List<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return;
        }
        List<String> callerPermissions = currentUser.permissionCodes();
        if (callerPermissions.contains(PermissionCodes.ALL_WILDCARD)) {
            return;
        }
        List<String> rolePermissions = rolePermissionMapper.selectPermissionCodesByRoleIds(roleIds);
        PrivilegeGuards.checkCanGrantPermissions(false, callerPermissions, rolePermissions);
    }

    private static String normalize(String username) {
        return username == null ? null : username.trim().toLowerCase(Locale.ROOT);
    }

    private static void checkPasswordBytes(String password) {
        if (password != null && password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BizException(BizCode.PASSWORD_TOO_LONG);
        }
    }
}
