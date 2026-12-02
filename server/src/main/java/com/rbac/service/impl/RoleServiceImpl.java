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
import com.rbac.common.security.CurrentUser;
import com.rbac.entity.rbac.PermissionCodes;
import com.rbac.entity.rbac.RoleCodes;
import com.rbac.entity.rbac.RoleStatus;
import com.rbac.entity.rbac.SysPermission;
import com.rbac.entity.rbac.SysRole;
import com.rbac.entity.rbac.dto.AssignPermissionsRequest;
import com.rbac.entity.rbac.dto.CreateRoleRequest;
import com.rbac.entity.rbac.dto.UpdateRoleRequest;
import com.rbac.entity.rbac.vo.RoleDetailVO;
import com.rbac.mapper.projection.RolePermissionCode;
import com.rbac.mapper.SysPermissionMapper;
import com.rbac.mapper.SysRoleMapper;
import com.rbac.mapper.SysRolePermissionMapper;
import com.rbac.mapper.SysUserRoleMapper;
import com.rbac.service.RbacAuthorities;
import com.rbac.service.RoleService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class RoleServiceImpl extends ServiceImpl<SysRoleMapper, SysRole> implements RoleService {

    private final SysPermissionMapper permissionMapper;
    private final SysRolePermissionMapper rolePermissionMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final RbacAuthorities rbacAuthorities;
    private final CurrentUser currentUser;
    private final Clock clock;

    public RoleServiceImpl(SysPermissionMapper permissionMapper,
                           SysRolePermissionMapper rolePermissionMapper,
                           SysUserRoleMapper userRoleMapper,
                           RbacAuthorities rbacAuthorities,
                           CurrentUser currentUser,
                           Clock clock) {
        this.permissionMapper = permissionMapper;
        this.rolePermissionMapper = rolePermissionMapper;
        this.userRoleMapper = userRoleMapper;
        this.rbacAuthorities = rbacAuthorities;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Override
    public PageResult<SysRole> listPage(long page, long size, String keyword) {
        PageBounds bounds = PageBounds.of(page, size);
        Page<SysRole> result = page(
                new Page<>(bounds.page(), bounds.size()),
                Wrappers.<SysRole>lambdaQuery()
                        .and(StringUtils.hasText(keyword), q -> q
                                .apply("LOWER(code) LIKE LOWER({0}) OR LOWER(name) LIKE LOWER({0})",
                                        OptionQuery.pattern(keyword)))
                        .orderByDesc(SysRole::getCreatedAt)
                        // Tiebreaker: rows created in the same millisecond have no stable order in
                        // the database, so LIMIT/OFFSET paging could show one twice and skip
                        // another.
                        .orderByDesc(SysRole::getId));
        List<SysRole> records = result.getRecords();
        if (!records.isEmpty()) {
            List<String> callerPermissions = currentUser.permissionCodes();
            boolean callerIsAdmin = callerPermissions.contains(PermissionCodes.ALL_WILDCARD);
            Map<Long, List<String>> permissionsByRole = rolePermissionMapper
                    .selectCodesByRoleIds(records.stream().map(SysRole::getId).toList())
                    .stream()
                    .collect(Collectors.groupingBy(RolePermissionCode::getRoleId,
                            Collectors.mapping(RolePermissionCode::getCode, Collectors.toList())));

            // The page tells the caller which rows it may act on, using the same rule the write
            // path enforces. Without it the UI can only offer role:write, which is true for a
            // delegated manager and still gets a 403 on a role that outranks it.
            records.forEach(role -> {
                List<String> rolePermissions = permissionsByRole.getOrDefault(role.getId(), List.of());
                boolean builtIn = Boolean.TRUE.equals(role.getBuiltIn());
                role.setManageable(PrivilegeGuards.canManageRole(
                        callerIsAdmin, builtIn, callerPermissions, rolePermissions));
                role.setPermissionsEditable(PrivilegeGuards.canEditRolePermissions(
                        callerIsAdmin, builtIn, callerPermissions, rolePermissions));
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
                    .map(RoleServiceImpl::toOption)
                    .toList();
        }
        return baseMapper.selectOptions(OptionQuery.pattern(keyword), OptionQuery.limit(limit)).stream()
                .map(RoleServiceImpl::toOption)
                .toList();
    }

    @Override
    public RoleDetailVO get(Long id) {
        SysRole role = require(id);
        List<String> permissionCodes = RoleCodes.ADMIN.equals(role.getCode())
                ? List.of(PermissionCodes.ALL_WILDCARD)
                : rolePermissionMapper.selectPermissionCodes(id);
        return new RoleDetailVO(role, permissionCodes, userRoleMapper.countUsersByRoleId(id));
    }

    @Override
    @Audited(action = "role.create", targetType = "role", targetIdFromResult = true)
    public SysRole create(CreateRoleRequest request) {
        String name = request.name() == null ? "" : request.name().trim();
        if (name.isEmpty()) {
            throw new BizException(BizCode.ROLE_NAME_REQUIRED);
        }
        String description = request.description() == null ? "" : request.description().trim();
        String code = request.code();
        if (count(Wrappers.<SysRole>lambdaQuery().eq(SysRole::getCode, code)) > 0) {
            throw new BizException(BizCode.ROLE_CODE_TAKEN);
        }

        OffsetDateTime now = OffsetDateTime.now(clock);
        SysRole role = new SysRole();
        role.setCode(code);
        role.setName(name);
        role.setDescription(description);
        role.setStatus(RoleStatus.ENABLED);
        role.setBuiltIn(false);
        role.setDeleted(0);
        role.setCreatedAt(now);
        role.setUpdatedAt(now);
        try {
            save(role);
        } catch (DuplicateKeyException e) {
            // Two requests can pass the count above at the same time; the unique index decides.
            throw new BizException(BizCode.ROLE_CODE_TAKEN);
        }
        return require(role.getId());
    }

    @Override
    @Transactional
    @Audited(action = "role.update", targetType = "role", recordChanges = true)
    public SysRole update(Long id, UpdateRoleRequest request) {
        // Locked like delete and assignPermissions: the delegation ceiling below reads the role's
        // current permissions, so a concurrent replacement must not land between that read and
        // this write.
        SysRole role = requireForUpdate(id);
        RoleGuards.checkUpdate(role, request.status(), currentUser.isAdmin());
        checkCanModifyRole(role);

        String name = null;
        if (request.name() != null) {
            name = request.name().trim();
            if (name.isEmpty()) {
                throw new BizException(BizCode.ROLE_NAME_REQUIRED);
            }
        }
        String description = request.description() == null ? null : request.description().trim();

        // A null field means "not sent", not "set to null"; recording it would turn every partial
        // update into an audit record claiming the other columns were cleared. The trimmed values
        // are recorded, not the raw request, so trailing whitespace is not a change.
        if (request.name() != null) {
            AuditTrail.change("name", role.getName(), name);
        }
        if (request.description() != null) {
            AuditTrail.change("description", role.getDescription(), description);
        }
        if (request.status() != null) {
            AuditTrail.change("status", role.getStatus(), request.status());
        }

        // Write only the fields that were sent: writing the whole row back would undo a concurrent
        // permission change or delete, because those happened after this row was read.
        boolean updated = lambdaUpdate()
                .eq(SysRole::getId, id)
                .set(request.name() != null, SysRole::getName, name)
                .set(request.description() != null, SysRole::getDescription, description)
                .set(request.status() != null, SysRole::getStatus, request.status())
                .set(SysRole::getUpdatedAt, OffsetDateTime.now(clock))
                .update();
        if (!updated) {
            throw new BizException(BizCode.ROLE_NOT_FOUND);
        }
        return require(id);
    }

    @Override
    @Transactional
    @Audited(action = "role.delete", targetType = "role")
    public void delete(Long id) {
        // Serialize against assignPermissions and against a user update that is resolving this
        // role, so the count cannot be invalidated between the check and the logic delete.
        SysRole role = requireForUpdate(id);
        // Authorization first: telling a manager who may not touch this role that it is still in
        // use hands them a fact about a role that is none of their business. Built-in roles still
        // answer BUILTIN_ROLE_IMMUTABLE from the guard below.
        checkCanModifyRole(role);
        RoleGuards.checkDelete(role, userRoleMapper.countUsersByRoleId(id));

        removeById(id);
        // A logic delete keeps the row, so the FK cascade never fires and the links need removing.
        // This also drops links left by users that were deleted before this role.
        userRoleMapper.deleteByRoleId(id);
        rolePermissionMapper.deleteByRoleId(id);
    }

    @Override
    @Transactional
    @Audited(action = "role.assign-permissions", targetType = "role", recordChanges = true)
    public RoleDetailVO assignPermissions(Long id, AssignPermissionsRequest request) {
        // The row lock also serializes two replacements, otherwise both could insert and the
        // resulting set would be their union instead of the set the later caller submitted.
        SysRole role = requireForUpdate(id);
        RoleGuards.checkPermissionsEditable(role);

        List<String> callerPermissions = currentUser.permissionCodes();
        // Read once: the same set is the delegation ceiling and the "before" side of the audit
        // entry, and a second query could see a change committed in between.
        List<String> currentCodes = rolePermissionMapper.selectPermissionCodes(id);
        PrivilegeGuards.checkCanModifyRole(
                callerPermissions.contains(PermissionCodes.ALL_WILDCARD), callerPermissions,
                currentCodes);

        // Sorted, so resubmitting the same set in another order is not recorded as a change.
        List<String> codes = request.codes().stream().distinct().sorted().toList();
        List<SysPermission> permissions = codes.isEmpty()
                ? List.of()
                : permissionMapper.selectList(Wrappers.<SysPermission>lambdaQuery()
                        .in(SysPermission::getCode, codes));
        if (permissions.size() != codes.size()) {
            Set<String> known = permissions.stream()
                    .map(SysPermission::getCode)
                    .collect(Collectors.toSet());
            String missing = codes.stream()
                    .filter(code -> !known.contains(code))
                    .collect(Collectors.joining(", "));
            throw new BizException(BizCode.UNKNOWN_PERMISSION, "Unknown permission: " + missing);
        }

        PrivilegeGuards.checkCanGrantPermissions(
                callerPermissions.contains(PermissionCodes.ALL_WILDCARD), callerPermissions, codes);

        AuditTrail.change("permissions", currentCodes, codes);

        rolePermissionMapper.deleteByRoleId(id);
        permissions.forEach(permission -> rolePermissionMapper.insert(id, permission.getId()));
        // The permissions changed even though no column of sys_role did, so the timestamp must too.
        lambdaUpdate()
                .eq(SysRole::getId, id)
                .set(SysRole::getUpdatedAt, OffsetDateTime.now(clock))
                .update();
        return get(id);
    }

    /**
     * A delegated role manager may only edit a role whose current permissions it already holds.
     * The current set is checked, not the request: otherwise it could disable a stronger role,
     * or replace its permissions with the subset it owns and silently strip the rest.
     */
    private void checkCanModifyRole(SysRole role) {
        List<String> callerPermissions = currentUser.permissionCodes();
        PrivilegeGuards.checkCanModifyRole(
                callerPermissions.contains(PermissionCodes.ALL_WILDCARD),
                callerPermissions,
                rolePermissionMapper.selectPermissionCodes(role.getId()));
    }

    /** The role name is the label; the code disambiguates roles with similar names. */
    private static OptionVO toOption(SysRole role) {
        return new OptionVO(role.getId(), role.getName(), role.getCode(),
                role.getStatus() == RoleStatus.DISABLED, role.getCode());
    }

    /**
     * Reads a role or answers 404. The permission query in {@link #get(Long)} is skipped here
     * because the write paths do not need it.
     */
    private SysRole require(Long id) {
        SysRole role = getById(id);
        if (role == null) {
            throw new BizException(BizCode.ROLE_NOT_FOUND);
        }
        return role;
    }

    /** Locks the role row for the rest of the transaction; 404 when it is gone. */
    private SysRole requireForUpdate(Long id) {
        SysRole role = lambdaQuery().eq(SysRole::getId, id).last("FOR UPDATE").one();
        if (role == null) {
            throw new BizException(BizCode.ROLE_NOT_FOUND);
        }
        return role;
    }
}
