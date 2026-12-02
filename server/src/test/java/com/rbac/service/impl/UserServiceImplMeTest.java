package com.rbac.service.impl;

import com.rbac.convert.UserConverter;
import com.rbac.entity.user.SysUser;
import com.rbac.entity.user.UserStatus;
import com.rbac.entity.user.vo.UserInfoVO;
import com.rbac.mapper.SysRoleMapper;
import com.rbac.mapper.SysRolePermissionMapper;
import com.rbac.mapper.SysUserMapper;
import com.rbac.mapper.SysUserRoleMapper;
import com.rbac.service.PermissionService;
import com.rbac.service.RbacAuthorities;
import com.rbac.support.TestDoubles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@code /api/auth/me} is what vben reads to decide which role based checks pass. It must report
 * the roles that are <em>active</em>, the same set the permission interceptor resolves; a disabled
 * role is still assigned, but it grants nothing.
 */
class UserServiceImplMeTest {

    private static final Long USER_ID = 7L;

    private final SysUserMapper mapper = mock(SysUserMapper.class);
    private final SysUserRoleMapper userRoleMapper = mock(SysUserRoleMapper.class);
    private final RbacAuthorities authorities = mock(RbacAuthorities.class);
    private final PermissionService permissionService = mock(PermissionService.class);

    private final UserServiceImpl service = new UserServiceImpl(
            mock(PasswordEncoder.class), mock(UserConverter.class), mock(StringRedisTemplate.class),
            mock(SysRoleMapper.class), mock(SysRolePermissionMapper.class), userRoleMapper,
            authorities, permissionService, TestDoubles.currentUser(USER_ID, "user:read"),
            TestDoubles.sessionIssuer(), TestDoubles.sessionRevoker(), TestDoubles.adminGuardLock(),
            TestDoubles.clock(), TestDoubles.loginThrottlePolicy());

    @BeforeEach
    void injectMapper() {
        ReflectionTestUtils.setField(service, "baseMapper", mapper);
    }

    @Test
    void reportsOnlyTheRolesThatAreCurrentlyActive() {
        when(mapper.selectById(USER_ID)).thenReturn(user("alice", "爱丽丝"));
        when(authorities.roleCodes(USER_ID)).thenReturn(List.of("USER"));
        when(permissionService.homePathFor(USER_ID)).thenReturn("/system/user");

        UserInfoVO info = service.me();

        assertThat(info.userId()).isEqualTo(USER_ID);
        assertThat(info.username()).isEqualTo("alice");
        assertThat(info.realName()).isEqualTo("爱丽丝");
        assertThat(info.roles()).containsExactly("USER");
        assertThat(info.homePath()).isEqualTo("/system/user");
        verify(authorities).roleCodes(USER_ID);
        // selectRoleCodes returns assigned roles including disabled ones; /me must not use it.
        verify(userRoleMapper, never()).selectRoleCodes(any());
    }

    @Test
    void answersWithNoRolesWhenTheActiveRoleQueryReturnsNull() {
        when(mapper.selectById(USER_ID)).thenReturn(user("alice", "爱丽丝"));
        when(authorities.roleCodes(USER_ID)).thenReturn(null);
        when(permissionService.homePathFor(USER_ID)).thenReturn("/");

        assertThat(service.me().roles()).isEmpty();
    }

    @Test
    void fallsBackToTheUsernameWhenTheNicknameIsBlank() {
        when(mapper.selectById(USER_ID)).thenReturn(user("alice", "  "));
        when(authorities.roleCodes(USER_ID)).thenReturn(List.of());
        when(permissionService.homePathFor(USER_ID)).thenReturn("/");

        assertThat(service.me().realName()).isEqualTo("alice");
    }

    private static SysUser user(String username, String nickname) {
        SysUser user = new SysUser();
        user.setId(USER_ID);
        user.setUsername(username);
        user.setNickname(nickname);
        user.setStatus(UserStatus.ENABLED);
        return user;
    }
}
