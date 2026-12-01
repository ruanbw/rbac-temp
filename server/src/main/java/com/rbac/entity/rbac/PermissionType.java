package com.rbac.entity.rbac;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * What a {@code sys_permission} row is in the vben menu tree.
 * <p>
 * The three values mirror the {@code type} field vben's backend access mode understands:
 * a {@code CATALOG} renders as a first-level directory, a {@code MENU} as a page backed by a
 * component, and a {@code BUTTON} as a permission point that never appears in the sidebar.
 * Stored by name in {@code sys_permission.type}.
 */
@Schema(description = "权限节点类型")
public enum PermissionType {

    @Schema(description = "目录，只用于分组，不对应页面组件")
    CATALOG,

    @Schema(description = "菜单，对应一个前端页面组件")
    MENU,

    @Schema(description = "按钮，只作为权限点，不出现在菜单里")
    BUTTON
}
