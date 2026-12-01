package com.rbac.entity.rbac.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * One route in the tree vben's backend access mode expects.
 * <p>
 * vben passes every {@code component} string through its view map, so a menu node carries
 * {@code /system/user/index} (relative to {@code apps/web-antd/src/views}) while a catalog
 * carries none and is rendered by the layout.
 *
 * @param name     route name, unique
 * @param path     route path
 * @param component view path for menus, null for catalogs
 * @param redirect optional redirect
 * @param meta     sidebar metadata
 * @param children child routes
 */
@Schema(description = "vben 动态路由")
public record RouteVO(
        @Schema(description = "路由名称", example = "SystemUser") String name,
        @Schema(description = "路由路径", example = "/system/user") String path,
        @Schema(description = "页面组件路径", example = "/system/user/index") String component,
        @Schema(description = "重定向路径") String redirect,
        @Schema(description = "菜单元信息") RouteMetaVO meta,
        @Schema(description = "子路由") List<RouteVO> children) {

    /**
     * @param title     sidebar title
     * @param icon      Iconify name
     * @param order     order among siblings
     * @param hideInMenu hide from the sidebar
     * @param keepAlive cache the page
     */
    @Schema(description = "vben 菜单元信息")
    public record RouteMetaVO(
            @Schema(description = "菜单标题", example = "用户管理") String title,
            @Schema(description = "图标", example = "carbon:user") String icon,
            @Schema(description = "排序", example = "1") Integer order,
            @Schema(description = "是否隐藏", example = "false") boolean hideInMenu,
            @Schema(description = "是否缓存", example = "false") boolean keepAlive) {
    }
}
