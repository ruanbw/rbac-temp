package com.rbac.entity.rbac.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Sets the whole permission set of a role: the submitted list replaces whatever was stored.
 * <p>
 * The codes are the {@code sys_permission.code} values of the nodes the role may use, buttons
 * included. A menu without its catalog still renders, because the route tree adds the catalogs
 * that contain a granted menu; the reverse (a catalog alone) grants nothing visible.
 */
@Schema(description = "设置角色权限请求；提交的列表会整体替换角色原有权限")
public record AssignPermissionsRequest(
        @Schema(description = "权限编码列表；空数组表示撤销角色上的全部权限",
                example = "[\"system:user:read\", \"system:role:read\"]")
        @NotNull(message = "codes must not be null")
        @Size(max = 500, message = "At most 500 permissions per role")
        List<@NotBlank(message = "permission code must not be blank")
             @Size(max = 64, message = "Permission code must not exceed 64 characters")
             String> codes
) {
}
