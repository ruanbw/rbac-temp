package com.rbac.entity.rbac;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;

/**
 * One node of the vben menu tree: a directory, a page or a permission point.
 * <p>
 * The row is the single source of truth for three things that used to live in three places:
 * the sidebar (catalogs and menus), the route table ({@code path}/{@code component}) and the
 * {@code @SaCheckPermission} codes ({@code code}). vben's backend access mode consumes the tree
 * as-is through {@code GET /api/auth/routes}, and the same rows are what a role is granted in
 * {@code sys_role_permission}.
 * <p>
 * Built-in rows are seeded from {@code sql/init.sql}: their structure (parent, type, name, path,
 * component, code) is fixed and they cannot be deleted, so the RBAC base always has a working menu
 * even if an operator empties every custom node. Title, icon, sort, visibility, status, keep-alive
 * and redirect stay editable.
 */
@Schema(description = "权限节点")
@TableName("sys_permission")
public class SysPermission {

    @Schema(description = "节点 ID", example = "2")
    @TableId(type = IdType.AUTO)
    private Long id;

    @Schema(description = "父节点 ID，一级节点为 null", example = "1")
    private Long parentId;

    @Schema(description = "节点类型", example = "MENU")
    private PermissionType type;

    @Schema(description = "节点名，作为 vben 路由 name，全局唯一", example = "SystemUser")
    private String name;

    @Schema(description = "路由路径，目录与菜单必填", example = "/system/user")
    private String path;

    @Schema(description = "页面组件路径，菜单必填", example = "/system/user/index")
    private String component;

    @Schema(description = "访问该节点时跳转的路径，一般留空由前端取第一个子菜单", example = "/system/user")
    private String redirect;

    @Schema(description = "权限码，注解与前端 v-access 使用它", example = "system:user:read")
    private String code;

    @Schema(description = "菜单标题", example = "用户管理")
    private String title;

    @Schema(description = "菜单图标（Iconify 名称）", example = "carbon:user")
    private String icon;

    @Schema(description = "同级排序，升序", example = "1")
    private Integer sort;

    @Schema(description = "节点状态", example = "ENABLED")
    private PermissionStatus status;

    @Schema(description = "是否在侧边栏显示", example = "true")
    private Boolean visible;

    @Schema(description = "页面是否被 keep-alive 缓存", example = "false")
    private Boolean keepAlive;

    @Schema(description = "是否内置节点；内置节点不可删除且结构字段不可修改", example = "true")
    private Boolean builtIn;

    @Schema(description = "创建时间", example = "2026-01-01T12:00:00+08:00")
    private OffsetDateTime createdAt;

    @Schema(description = "更新时间", example = "2026-01-01T12:00:00+08:00")
    private OffsetDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getParentId() {
        return parentId;
    }

    public void setParentId(Long parentId) {
        this.parentId = parentId;
    }

    public PermissionType getType() {
        return type;
    }

    public void setType(PermissionType type) {
        this.type = type;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public String getComponent() {
        return component;
    }

    public void setComponent(String component) {
        this.component = component;
    }

    public String getRedirect() {
        return redirect;
    }

    public void setRedirect(String redirect) {
        this.redirect = redirect;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getIcon() {
        return icon;
    }

    public void setIcon(String icon) {
        this.icon = icon;
    }

    public Integer getSort() {
        return sort;
    }

    public void setSort(Integer sort) {
        this.sort = sort;
    }

    public PermissionStatus getStatus() {
        return status;
    }

    public void setStatus(PermissionStatus status) {
        this.status = status;
    }

    public Boolean getVisible() {
        return visible;
    }

    public void setVisible(Boolean visible) {
        this.visible = visible;
    }

    public Boolean getKeepAlive() {
        return keepAlive;
    }

    public void setKeepAlive(Boolean keepAlive) {
        this.keepAlive = keepAlive;
    }

    public Boolean getBuiltIn() {
        return builtIn;
    }

    public void setBuiltIn(Boolean builtIn) {
        this.builtIn = builtIn;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
