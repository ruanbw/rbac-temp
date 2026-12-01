package com.rbac.entity.rbac;

import java.util.List;

/**
 * Every permission code the code checks. Annotations reference these constants, the frontend
 * checks them with {@code v-access:code}, and the seeded rows in {@code sql/init.sql} must match
 * them; {@code PermissionCodesTest} fails when a code is missing from the seed, so an endpoint
 * cannot silently end up with a permission no role can ever be granted.
 * <p>
 * The namespace is {@code system:*} because every node here belongs to the RBAC base itself.
 * A derived project adds its own prefixes (for example {@code order:read}) and its own rows; the
 * table structure already supports it, no code change in this class is required unless the new
 * code is checked from an annotation.
 */
public final class PermissionCodes {

    /** Grants nothing by itself; it is the code of the "系统管理" catalog node. */
    public static final String SYSTEM_READ = "system:read";

    public static final String USER_READ = "system:user:read";
    public static final String USER_CREATE = "system:user:create";
    public static final String USER_UPDATE = "system:user:update";
    public static final String USER_DELETE = "system:user:delete";
    public static final String USER_RESET_PASSWORD = "system:user:reset-password";

    public static final String ROLE_READ = "system:role:read";
    public static final String ROLE_CREATE = "system:role:create";
    public static final String ROLE_UPDATE = "system:role:update";
    public static final String ROLE_DELETE = "system:role:delete";
    public static final String ROLE_ASSIGN = "system:role:assign";

    public static final String PERMISSION_READ = "system:permission:read";
    public static final String PERMISSION_CREATE = "system:permission:create";
    public static final String PERMISSION_UPDATE = "system:permission:update";
    public static final String PERMISSION_DELETE = "system:permission:delete";

    /** What Sa-Token matches against every code; {@code ADMIN} gets exactly this list. */
    public static final String ALL_WILDCARD = "*";

    /** The built-in catalog, in the order the SQL seed lists it. */
    public static final List<String> ALL = List.of(
            SYSTEM_READ,
            USER_READ,
            USER_CREATE,
            USER_UPDATE,
            USER_DELETE,
            USER_RESET_PASSWORD,
            ROLE_READ,
            ROLE_CREATE,
            ROLE_UPDATE,
            ROLE_DELETE,
            ROLE_ASSIGN,
            PERMISSION_READ,
            PERMISSION_CREATE,
            PERMISSION_UPDATE,
            PERMISSION_DELETE);

    private PermissionCodes() {
    }
}
