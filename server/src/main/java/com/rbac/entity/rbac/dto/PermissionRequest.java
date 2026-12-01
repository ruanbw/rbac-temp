package com.rbac.entity.rbac.dto;

import com.rbac.entity.rbac.PermissionStatus;
import com.rbac.entity.rbac.PermissionType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Create/update payload for one menu-tree node. The same body is used by both operations:
 * a node is small enough that a full replace is simpler than a patch, and the frontend form
 * already holds every field.
 *
 * @param parentId  parent node; must be null for a catalog, a catalog for a menu, a menu for a button
 * @param type      what the node is
 * @param name      route name, globally unique, ASCII identifier
 * @param path      route path for catalogs and menus, null for buttons
 * @param component view path for menus, null otherwise
 * @param redirect  optional redirect, null to let vben pick the first child
 * @param code      permission code, required for every node (a role can grant a whole group)
 * @param title     sidebar title
 * @param icon      Iconify icon name
 * @param sort      order among siblings
 * @param status    enabled/disabled, defaults to enabled
 * @param visible   whether the sidebar shows it, defaults to true
 * @param keepAlive whether the page is cached, defaults to false
 */
@Schema(description = "权限节点创建/更新请求")
public record PermissionRequest(
        @Schema(description = "父节点 ID，一级节点为 null", example = "1") Long parentId,
        @Schema(description = "节点类型", example = "MENU") @NotNull PermissionType type,
        @Schema(description = "路由名称", example = "SystemUser")
        @NotBlank @Size(max = 64) @Pattern(regexp = "^[A-Za-z][A-Za-z0-9_]*$",
                message = "must start with a letter and contain only letters, digits and underscores")
        String name,
        @Schema(description = "路由路径", example = "/system/user") @Size(max = 128) String path,
        @Schema(description = "页面组件路径", example = "/system/user/index") @Size(max = 128)
        String component,
        @Schema(description = "重定向路径", example = "/system/user") @Size(max = 128) String redirect,
        @Schema(description = "权限码：每个节点必填，目录用 system:read 这类聚合码", example = "system:user:read")
        @Size(max = 64) @Pattern(regexp = "^[a-z][a-z0-9:_-]*$", message = "must be lowercase")
        String code,
        @Schema(description = "菜单标题", example = "用户管理") @NotBlank @Size(max = 64) String title,
        @Schema(description = "图标", example = "carbon:user") @Size(max = 64) String icon,
        @Schema(description = "同级排序", example = "1") @Min(0) @Max(9999) Integer sort,
        @Schema(description = "状态", example = "ENABLED") PermissionStatus status,
        @Schema(description = "是否在侧边栏显示", example = "true") Boolean visible,
        @Schema(description = "是否缓存页面", example = "false") Boolean keepAlive) {
}
