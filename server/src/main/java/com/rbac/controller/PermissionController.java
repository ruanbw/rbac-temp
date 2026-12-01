package com.rbac.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.rbac.common.api.Result;
import com.rbac.config.OpenApiConfig;
import com.rbac.entity.rbac.PermissionCodes;
import com.rbac.entity.rbac.dto.PermissionRequest;
import com.rbac.entity.rbac.vo.PermissionVO;
import com.rbac.service.PermissionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The menu tree the admin console renders: directories, pages and permission points in one place.
 * <p>
 * Reading is also allowed to {@code system:role:assign} because the role screen has to draw the
 * tree before it can submit a selection; without that the assign button would open an empty modal.
 */
@Tag(name = "权限管理", description = "vben 菜单/按钮树，决定侧边栏、路由与权限码")
@SecurityRequirement(name = OpenApiConfig.TOKEN_SCHEME)
@RestController
@RequestMapping("/api/permissions")
public class PermissionController {

    private final PermissionService permissionService;

    public PermissionController(PermissionService permissionService) {
        this.permissionService = permissionService;
    }

    @Operation(summary = "查询权限树", description = "返回完整树，按钮节点也包含在内，按 sort、id 升序。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "权限树"),
            @ApiResponse(responseCode = "403", description = "缺少 system:permission:read 或 system:role:assign 权限")
    })
    @SaCheckPermission(value = {PermissionCodes.PERMISSION_READ, PermissionCodes.ROLE_ASSIGN}, mode = SaMode.OR)
    @GetMapping
    public Result<List<PermissionVO>> tree() {
        return Result.ok(permissionService.tree());
    }

    @Operation(summary = "查询单个权限节点", description = "不含子节点。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "权限节点"),
            @ApiResponse(responseCode = "404", description = "节点不存在")
    })
    @SaCheckPermission(value = {PermissionCodes.PERMISSION_READ, PermissionCodes.ROLE_ASSIGN}, mode = SaMode.OR)
    @GetMapping("/{id}")
    public Result<PermissionVO> get(@PathVariable Long id) {
        return Result.ok(permissionService.get(id));
    }

    @Operation(summary = "新增权限节点",
            description = "目录无父节点，菜单挂在目录下，按钮挂在菜单下；内置节点不可修改。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "新增后的节点"),
            @ApiResponse(responseCode = "400", description = "层级不合法"),
            @ApiResponse(responseCode = "409", description = "name 或 code 已存在")
    })
    @SaCheckPermission(PermissionCodes.PERMISSION_CREATE)
    @PostMapping
    public Result<PermissionVO> create(@Valid @RequestBody PermissionRequest request) {
        return Result.ok(permissionService.create(request));
    }

    @Operation(summary = "更新权限节点", description = "全量更新；内置节点只允许修改标题、图标、排序、可见性、状态、缓存与重定向。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "更新后的节点"),
            @ApiResponse(responseCode = "400", description = "层级不合法"),
            @ApiResponse(responseCode = "404", description = "节点不存在"),
            @ApiResponse(responseCode = "409", description = "内置节点、name 或 code 冲突")
    })
    @SaCheckPermission(PermissionCodes.PERMISSION_UPDATE)
    @PutMapping("/{id}")
    public Result<PermissionVO> update(@PathVariable Long id, @Valid @RequestBody PermissionRequest request) {
        return Result.ok(permissionService.update(id, request));
    }

    @Operation(summary = "删除权限节点", description = "只能删除叶子节点；内置节点不可删除。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "已删除"),
            @ApiResponse(responseCode = "404", description = "节点不存在"),
            @ApiResponse(responseCode = "409", description = "内置节点或仍有子节点")
    })
    @SaCheckPermission(PermissionCodes.PERMISSION_DELETE)
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        permissionService.delete(id);
        return Result.ok();
    }
}
