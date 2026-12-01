package com.rbac.controller;

import com.rbac.common.api.Result;
import com.rbac.common.security.CurrentUser;
import com.rbac.common.security.SessionRevoker;
import com.rbac.config.OpenApiConfig;
import com.rbac.entity.rbac.vo.RouteVO;
import com.rbac.entity.user.dto.LoginRequest;
import com.rbac.entity.user.vo.LoginVO;
import com.rbac.entity.user.vo.UserInfoVO;
import com.rbac.service.PermissionService;
import com.rbac.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Everything vben asks for while it boots: a token, the user, the codes and the route tree.
 * <p>
 * The three read endpoints are shaped after vben's own mock API on purpose — {@code /me} returns
 * the user info object, {@code /codes} the string list {@code v-access} compares against, and
 * {@code /routes} the tree the backend access mode turns into router entries.
 */
@Tag(name = "认证", description = "登录、登出、当前用户、权限码与动态路由")
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserService userService;
    private final PermissionService permissionService;
    private final CurrentUser currentUser;
    private final SessionRevoker sessionRevoker;

    public AuthController(UserService userService, PermissionService permissionService,
                          CurrentUser currentUser, SessionRevoker sessionRevoker) {
        this.userService = userService;
        this.permissionService = permissionService;
        this.currentUser = currentUser;
        this.sessionRevoker = sessionRevoker;
    }

    @Operation(summary = "登录",
            description = "校验用户名和密码，成功后返回 accessToken；后续请求在请求头 "
                    + "`Authorization: Bearer <accessToken>` 中携带。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "登录成功"),
            @ApiResponse(responseCode = "401", description = "用户名或密码错误，或账号已被禁用"),
            @ApiResponse(responseCode = "429", description = "失败次数过多，暂时拒绝登录")
    })
    @PostMapping("/login")
    public Result<LoginVO> login(@Valid @RequestBody LoginRequest request) {
        return Result.ok(userService.login(request));
    }

    @Operation(summary = "登出", description = "清除当前会话；未登录时同样返回成功。")
    @ApiResponse(responseCode = "200", description = "已登出")
    @PostMapping("/logout")
    public Result<Void> logout() {
        if (currentUser.isLogin()) {
            sessionRevoker.revokeCurrent();
        }
        return Result.ok();
    }

    @Operation(summary = "当前登录用户", description = "返回 vben 需要的用户信息与登录后落地页。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "当前用户信息"),
            @ApiResponse(responseCode = "401", description = "未登录或会话已失效")
    })
    @SecurityRequirement(name = OpenApiConfig.TOKEN_SCHEME)
    @GetMapping("/me")
    public Result<UserInfoVO> me() {
        return Result.ok(userService.me());
    }

    @Operation(summary = "当前用户权限码",
            description = "返回当前用户全部生效权限码，供前端 v-access:code 判断；内置 ADMIN 返回全部启用码。")
    @SecurityRequirement(name = OpenApiConfig.TOKEN_SCHEME)
    @GetMapping("/codes")
    public Result<List<String>> codes() {
        return Result.ok(permissionService.codesFor(currentUser.id()));
    }

    @Operation(summary = "当前用户动态路由",
            description = "返回 vben backend 模式可直接消费的路由树，只含目录与菜单，不含按钮。")
    @SecurityRequirement(name = OpenApiConfig.TOKEN_SCHEME)
    @GetMapping("/routes")
    public Result<List<RouteVO>> routes() {
        return Result.ok(permissionService.routesFor(currentUser.id()));
    }
}
