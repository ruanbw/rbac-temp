package com.rbac.entity.rbac.vo;

import com.rbac.entity.rbac.PermissionStatus;
import com.rbac.entity.rbac.PermissionType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * A permission node as the API returns it, with its children already nested.
 * <p>
 * The frontend table consumes the tree directly (antd {@code a-table} with {@code children}),
 * and the role permission modal renders the same structure as a checkable tree, so one shape
 * serves both instead of a flat list the client would have to fold again.
 *
 * @param children child nodes, empty for a leaf
 */
@Schema(description = "权限节点")
public record PermissionVO(
        @Schema(description = "节点 ID", example = "2") Long id,
        @Schema(description = "父节点 ID", example = "1") Long parentId,
        @Schema(description = "节点类型", example = "MENU") PermissionType type,
        @Schema(description = "路由名称", example = "SystemUser") String name,
        @Schema(description = "路由路径", example = "/system/user") String path,
        @Schema(description = "页面组件路径", example = "/system/user/index") String component,
        @Schema(description = "重定向路径") String redirect,
        @Schema(description = "权限码", example = "system:user:read") String code,
        @Schema(description = "菜单标题", example = "用户管理") String title,
        @Schema(description = "图标", example = "carbon:user") String icon,
        @Schema(description = "同级排序", example = "1") Integer sort,
        @Schema(description = "状态", example = "ENABLED") PermissionStatus status,
        @Schema(description = "是否显示", example = "true") Boolean visible,
        @Schema(description = "是否缓存页面", example = "false") Boolean keepAlive,
        @Schema(description = "是否内置", example = "true") Boolean builtIn,
        @Schema(description = "创建时间") OffsetDateTime createdAt,
        @Schema(description = "更新时间") OffsetDateTime updatedAt,
        @Schema(description = "子节点") List<PermissionVO> children) {
}
