package com.rbac.entity.rbac;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Whether a permission node is handed out. Stored by name in {@code sys_permission.status}.
 * <p>
 * Disabling a node hides it from every role without deleting the row or its assignments, so a
 * derived project can retire a page and still keep the audit history that references it.
 */
@Schema(description = "权限节点状态")
public enum PermissionStatus {

    @Schema(description = "启用，节点参与鉴权与菜单下发")
    ENABLED,

    @Schema(description = "禁用，节点不参与鉴权与菜单下发")
    DISABLED
}
