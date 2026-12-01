package com.rbac.entity.user.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * What a successful login returns.
 * <p>
 * The vben frontend only reads {@code accessToken}; {@code expiresIn} is exposed so a client can
 * refresh its own countdown without decoding the token. The header name and prefix are fixed by
 * configuration ({@code Authorization: Bearer <accessToken>}), so they are not repeated here.
 *
 * @param accessToken opaque session token
 * @param expiresIn   seconds until the token expires
 */
@Schema(description = "登录结果")
public record LoginVO(
        @Schema(description = "访问令牌，放在 Authorization: Bearer 头里", example = "a1b2c3d4")
        String accessToken,
        @Schema(description = "有效期（秒）", example = "28800") long expiresIn) {
}
