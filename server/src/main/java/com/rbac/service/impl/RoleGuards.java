package com.rbac.service.impl;

import com.rbac.common.error.BizCode;
import com.rbac.common.exception.BizException;
import com.rbac.entity.rbac.RoleStatus;
import com.rbac.entity.rbac.SysRole;

/**
 * The rules that protect the roles the installation depends on: the two built-in roles must stay,
 * a role that still holds assignments cannot be deleted, and {@code ADMIN} is always a superuser.
 * Decisions only — the caller supplies the assignment count it just read.
 */
final class RoleGuards {

    private RoleGuards() {
    }

    /**
     * Only an administrator may touch a built-in role, and even then it cannot be disabled:
     * disabling it would silently take its permissions away.
     * <p>
     * The administrator requirement is not decoration. {@code ADMIN} answers every check with the
     * code-owned {@code '*'} wildcard, so its rows in {@code sys_role_permission} are empty and
     * the "permissions you already hold" ceiling in {@link PrivilegeGuards} cannot see them — a
     * {@code role:write} holder would otherwise be free to rename a role it cannot describe.
     */
    static void checkUpdate(SysRole role, RoleStatus newStatus, boolean callerIsAdmin) {
        if (!isBuiltIn(role)) {
            return;
        }
        if (!callerIsAdmin) {
            throw new BizException(BizCode.BUILTIN_ROLE_IMMUTABLE,
                    "Only an administrator can change a built-in role");
        }
        if (newStatus == RoleStatus.DISABLED) {
            throw new BizException(BizCode.BUILTIN_ROLE_IMMUTABLE, "Built-in roles cannot be disabled");
        }
    }

    /**
     * @param assignedUsers users currently holding the role; only checked when the role is deletable
     */
    static void checkDelete(SysRole role, long assignedUsers) {
        if (isBuiltIn(role)) {
            throw new BizException(BizCode.BUILTIN_ROLE_IMMUTABLE, "Built-in roles cannot be deleted");
        }
        if (assignedUsers > 0) {
            throw new BizException(BizCode.ROLE_IN_USE,
                    "Role is assigned to " + assignedUsers + " user(s); remove the assignments first");
        }
    }

    /**
     * Both built-in roles are part of the installation's contract: USER is the default for new
     * accounts, and ADMIN answers every check with the {@code '*'} wildcard. Editing either one at
     * runtime would change what every account gets in a single call.
     */
    static void checkPermissionsEditable(SysRole role) {
        if (isBuiltIn(role)) {
            throw new BizException(BizCode.BUILTIN_ROLE_IMMUTABLE,
                    "Built-in roles cannot have their permissions edited");
        }
    }

    private static boolean isBuiltIn(SysRole role) {
        return Boolean.TRUE.equals(role.getBuiltIn());
    }
}
