package com.rbac.config;

import cn.dev33.satoken.stp.StpInterface;
import cn.dev33.satoken.stp.StpUtil;
import com.rbac.service.RbacAuthorities;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Roles and permissions come from the RBAC tables on every check, so disabling a user,
 * disabling a role or changing a role's permissions takes effect immediately even if the
 * token is still valid.
 * <p>
 * Only the default {@code login} type maps to {@code sys_user}; any other login type gets an
 * empty answer so a future non-admin caller can never inherit an administrator's authorities.
 */
@Component
public class StpInterfaceImpl implements StpInterface {

    private final RbacAuthorities authorities;

    public StpInterfaceImpl(RbacAuthorities authorities) {
        this.authorities = authorities;
    }

    @Override
    public List<String> getRoleList(Object loginId, String loginType) {
        if (!isAdminLoginType(loginType)) {
            return List.of();
        }
        return authorities.roleCodes(toUserId(loginId));
    }

    @Override
    public List<String> getPermissionList(Object loginId, String loginType) {
        if (!isAdminLoginType(loginType)) {
            return List.of();
        }
        return authorities.permissionCodes(toUserId(loginId));
    }

    private static boolean isAdminLoginType(String loginType) {
        return StpUtil.TYPE.equals(loginType);
    }

    private static Long toUserId(Object loginId) {
        return Long.valueOf(loginId.toString());
    }
}
