package com.rbac.service.impl;

import com.rbac.common.exception.BizException;
import com.rbac.convert.UserConverter;
import com.rbac.entity.user.dto.LoginRequest;
import com.rbac.mapper.SysRoleMapper;
import com.rbac.mapper.SysRolePermissionMapper;
import com.rbac.mapper.SysUserRoleMapper;
import com.rbac.service.PermissionService;
import com.rbac.service.RbacAuthorities;
import com.rbac.support.TestDoubles;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class UserServiceImplLoginTest {

    private final UserServiceImpl service = new UserServiceImpl(
            mock(PasswordEncoder.class), mock(UserConverter.class), mock(StringRedisTemplate.class),
            mock(SysRoleMapper.class), mock(SysRolePermissionMapper.class),
            mock(SysUserRoleMapper.class), mock(RbacAuthorities.class),
            mock(PermissionService.class), TestDoubles.anonymous(), TestDoubles.sessionIssuer(), TestDoubles.sessionRevoker(),
            TestDoubles.adminGuardLock(), TestDoubles.clock(), TestDoubles.loginThrottlePolicy());

    @Test
    void rejectsAPasswordLongerThanBcryptReads() {
        // BCrypt only looks at the first 72 bytes, so a 73-byte attempt would be accepted as a
        // prefix match. It is rejected before the account is even looked up.
        String tooLong = "a".repeat(73);

        assertThatThrownBy(() -> service.login(new LoginRequest("bob", tooLong)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("72 bytes");
    }
}
