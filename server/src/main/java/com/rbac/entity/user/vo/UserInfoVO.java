package com.rbac.entity.user.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * The shape vben's {@code /user/info} call expects, and what {@code /api/auth/me} returns.
 * <p>
 * {@code homePath} is not cosmetic: after login vben navigates to {@code userInfo.homePath} (or
 * the preference default when it is missing), so it must be a path the current user can actually
 * open. The service resolves it from the same menu tree that {@code /api/auth/routes} returns.
 *
 * @param userId   account id
 * @param username login name
 * @param realName display name (the nickname, or the username when the nickname is blank)
 * @param avatar   avatar URL, may be null
 * @param roles    role codes, for vben's role based checks
 * @param homePath first page the user can open
 */
@Schema(description = "当前登录用户")
public record UserInfoVO(
        @Schema(description = "用户 ID", example = "1") Long userId,
        @Schema(description = "用户名", example = "admin") String username,
        @Schema(description = "显示名称", example = "管理员") String realName,
        @Schema(description = "头像地址") String avatar,
        @Schema(description = "角色编码", example = "[\"ADMIN\"]") List<String> roles,
        @Schema(description = "登录后落地页", example = "/system/user") String homePath) {
}
