package com.rbac.service.impl;

import com.rbac.common.audit.AuditTrail;
import com.rbac.common.error.BizCode;
import com.rbac.common.exception.BizException;
import com.rbac.entity.rbac.PermissionStatus;
import com.rbac.entity.rbac.PermissionType;
import com.rbac.entity.rbac.SysPermission;
import com.rbac.entity.rbac.dto.PermissionRequest;
import com.rbac.entity.rbac.vo.PermissionVO;
import com.rbac.entity.rbac.vo.RouteVO;
import com.rbac.mapper.SysPermissionMapper;
import com.rbac.mapper.SysRolePermissionMapper;
import com.rbac.service.RbacAuthorities;
import com.rbac.support.TestDoubles;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The permission tree is the contract between the admin UI and the server: the shape of the
 * nested tree, which nodes end up in a user's route tree, and the invariants a write must keep.
 * All of it is pure in-memory logic over the rows {@code SysPermissionMapper} returns, so the
 * mapper is mocked and no database is needed.
 */
class PermissionServiceImplTest {

    private static final Long USER_ID = 7L;

    private final SysPermissionMapper mapper = mock(SysPermissionMapper.class);
    private final SysRolePermissionMapper rolePermissionMapper = mock(SysRolePermissionMapper.class);
    private final RbacAuthorities authorities = mock(RbacAuthorities.class);
    private final PermissionServiceImpl service =
            new PermissionServiceImpl(mapper, rolePermissionMapper, authorities, TestDoubles.clock());

    @Test
    void treeNestsChildrenUnderTheirParent() {
        when(mapper.selectList(any())).thenReturn(List.of(
                catalog(1L, "System", "/system", "system:read"),
                menu(2L, 1L, "SystemUser", "/system/user", "system:user:read"),
                button(3L, 2L, "UserCreate", "system:user:create")));

        List<PermissionVO> tree = service.tree();

        assertThat(tree).hasSize(1);
        PermissionVO system = tree.get(0);
        assertThat(system.name()).isEqualTo("System");
        assertThat(system.children()).extracting(PermissionVO::name).containsExactly("SystemUser");
        assertThat(system.children().get(0).children())
                .extracting(PermissionVO::code).containsExactly("system:user:create");
    }

    @Test
    void routesKeepOnlyGrantedMenusAndTheirCatalog() {
        when(mapper.selectList(any())).thenReturn(sampleTree());
        when(authorities.isAdmin(USER_ID)).thenReturn(false);
        when(authorities.permissionCodes(USER_ID)).thenReturn(List.of("system:user:read"));

        List<RouteVO> routes = service.routesFor(USER_ID);

        assertThat(routes).hasSize(1);
        assertThat(routes.get(0).path()).isEqualTo("/system");
        assertThat(routes.get(0).children()).extracting(RouteVO::path)
                .containsExactly("/system/user");
        assertThat(routes.get(0).children().get(0).meta().title()).isEqualTo("SystemUser");
    }

    @Test
    void routesOmitACatalogWhenNoMenuUnderItWasGranted() {
        when(mapper.selectList(any())).thenReturn(sampleTree());
        when(authorities.isAdmin(USER_ID)).thenReturn(false);
        when(authorities.permissionCodes(USER_ID)).thenReturn(List.of("system:role:read"));

        List<RouteVO> routes = service.routesFor(USER_ID);

        assertThat(routes).hasSize(1);
        assertThat(routes.get(0).children()).extracting(RouteVO::path)
                .containsExactly("/system/role");
    }

    @Test
    void routesAreEmptyWhenNothingWasGranted() {
        when(mapper.selectList(any())).thenReturn(sampleTree());
        when(authorities.isAdmin(USER_ID)).thenReturn(false);
        when(authorities.permissionCodes(USER_ID)).thenReturn(List.of());

        assertThat(service.routesFor(USER_ID)).isEmpty();
        assertThat(service.homePathFor(USER_ID)).isEqualTo("/");
    }

    @Test
    void homePathIsTheFirstRoutableMenu() {
        when(mapper.selectList(any())).thenReturn(sampleTree());
        when(authorities.isAdmin(USER_ID)).thenReturn(false);
        when(authorities.permissionCodes(USER_ID)).thenReturn(List.of("system:user:read"));

        assertThat(service.homePathFor(USER_ID)).isEqualTo("/system/user");
    }

    @Test
    void anAdminReceivesEveryEnabledCode() {
        when(mapper.selectList(any())).thenReturn(sampleTree());
        when(authorities.isAdmin(USER_ID)).thenReturn(true);

        assertThat(service.codesFor(USER_ID)).containsExactlyInAnyOrder(
                "system:read", "system:user:read", "system:user:create",
                "system:role:read", "system:role:assign");
        // The wildcard is a route-tree concept only; the UI needs concrete codes.
        assertThat(service.codesFor(USER_ID)).doesNotContain("*");
    }

    @Test
    void codesForDropsCodesThatAreNotInTheTree() {
        // The mapper only returns enabled rows; codes granted in the role table but no longer
        // present in the tree must not reach the UI.
        when(mapper.selectList(any())).thenReturn(List.of(
                catalog(1L, "System", "/system", "system:read"),
                menu(2L, 1L, "SystemUser", "/system/user", "system:user:read")));
        when(authorities.isAdmin(USER_ID)).thenReturn(false);
        when(authorities.permissionCodes(USER_ID))
                .thenReturn(List.of("system:user:read", "system:retired:read"));

        assertThat(service.codesFor(USER_ID)).containsExactly("system:user:read");
    }

    @Test
    void createRejectsAMenuWithoutACode() {
        when(mapper.selectById(1L)).thenReturn(catalog(1L, "System", "/system", "system:read"));

        BizException error = catchThrowableOfType(() -> service.create(new PermissionRequest(
                1L, PermissionType.MENU, "SystemUser", "/system/user", "/system/user/index",
                null, null, "用户管理", null, 10, PermissionStatus.ENABLED, true, false)),
                BizException.class);

        assertThat(error.getErrorCode()).isEqualTo(BizCode.PERMISSION_CODE_REQUIRED.code());
        verify(mapper, never()).insert(any(SysPermission.class));
    }

    @Test
    void createRejectsAButtonUnderACatalog() {
        when(mapper.selectById(1L)).thenReturn(catalog(1L, "System", "/system", "system:read"));

        BizException error = catchThrowableOfType(() -> service.create(new PermissionRequest(
                1L, PermissionType.BUTTON, "UserCreate", null, null,
                null, null, "新建用户", null, 10, null, null, null)),
                BizException.class);

        assertThat(error.getErrorCode()).isEqualTo(BizCode.PERMISSION_HIERARCHY_INVALID.code());
    }

    @Test
    void createRejectsACatalogWithoutACode() {
        BizException error = catchThrowableOfType(() -> service.create(new PermissionRequest(
                null, PermissionType.CATALOG, "Reports", "/reports", null,
                null, null, "报表", null, 10, null, null, null)),
                BizException.class);

        // The schema requires a code on every node, so a directory without one would only fail
        // later, as a database constraint violation.
        assertThat(error.getErrorCode()).isEqualTo(BizCode.PERMISSION_CODE_REQUIRED.code());
        verify(mapper, never()).insert(any(SysPermission.class));
    }

    @Test
    void createRejectsADuplicatePath() {
        // name, code and path are each checked with a count query; only the last one collides.
        when(mapper.selectCount(any())).thenReturn(0L, 0L, 1L);

        BizException error = catchThrowableOfType(() -> service.create(new PermissionRequest(
                null, PermissionType.CATALOG, "Reports", "/reports", null,
                null, "reports:read", "报表", null, 10, null, null, null)),
                BizException.class);

        assertThat(error.getErrorCode()).isEqualTo(BizCode.PERMISSION_PATH_TAKEN.code());
        verify(mapper, never()).insert(any(SysPermission.class));
    }

    @Test
    void updateLetsAnOperatorRelabelABuiltInNode() {
        SysPermission node = builtIn(menu(2L, 1L, "SystemUser", "/system/user", "system:user:read"));
        when(mapper.selectById(2L)).thenReturn(node);
        when(mapper.selectById(1L)).thenReturn(catalog(1L, "System", "/system", "system:read"));
        when(mapper.selectCount(any())).thenReturn(0L);

        PermissionVO updated = service.update(2L, new PermissionRequest(
                1L, PermissionType.MENU, "SystemUser", "/system/user", "/system/user/index",
                null, "system:user:read", "账号管理", "lucide:users", 5,
                PermissionStatus.ENABLED, true, false));

        assertThat(updated.title()).isEqualTo("账号管理");
        assertThat(updated.sort()).isEqualTo(5);
        verify(mapper).update(any(), any());
    }

    @Test
    void updateRejectsAStructuralChangeToABuiltInNode() {
        SysPermission node = builtIn(menu(2L, 1L, "SystemUser", "/system/user", "system:user:read"));
        when(mapper.selectById(2L)).thenReturn(node);

        BizException error = catchThrowableOfType(() -> service.update(2L, new PermissionRequest(
                1L, PermissionType.MENU, "SystemUser", "/system/user", "/system/user/index",
                null, "system:user:list", "用户管理", null, 10,
                PermissionStatus.ENABLED, true, false)), BizException.class);

        assertThat(error.getErrorCode()).isEqualTo(BizCode.BUILTIN_PERMISSION_IMMUTABLE.code());
        verify(mapper, never()).update(any(), any());
    }

    @Test
    void deleteRejectsABuiltInNode() {
        when(mapper.selectById(2L)).thenReturn(builtIn(
                menu(2L, 1L, "SystemUser", "/system/user", "system:user:read")));

        BizException error = catchThrowableOfType(() -> service.delete(2L), BizException.class);

        assertThat(error.getErrorCode()).isEqualTo(BizCode.BUILTIN_PERMISSION_IMMUTABLE.code());
        verify(mapper, never()).deleteById(2L);
    }

    @Test
    void deleteRejectsANodeThatStillHasChildren() {
        when(mapper.selectById(1L)).thenReturn(catalog(1L, "System", "/system", "system:read"));
        when(mapper.selectCount(any())).thenReturn(1L);

        BizException error = catchThrowableOfType(() -> service.delete(1L), BizException.class);

        assertThat(error.getErrorCode()).isEqualTo(BizCode.PERMISSION_HAS_CHILDREN.code());
        verify(mapper, never()).deleteById(1L);
    }

    @Test
    void deleteRemovesALeafNode() {
        when(mapper.selectById(9L)).thenReturn(button(9L, 2L, "UserCreate", "system:user:create"));
        when(mapper.selectCount(any())).thenReturn(0L);

        service.delete(9L);

        verify(mapper).deleteById(9L);
    }

    @Test
    void deleteRecordsTheRolesThatLoseTheNode() {
        // The delete cascades through sys_role_permission; after it those rows are gone, so the
        // roles have to be read first or the audit entry cannot name who was affected.
        when(mapper.selectById(9L)).thenReturn(button(9L, 2L, "UserCreate", "system:user:create"));
        when(mapper.selectCount(any())).thenReturn(0L);
        when(rolePermissionMapper.selectRoleIdsByPermissionId(9L)).thenReturn(List.of(3L, 4L));

        service.delete(9L);

        assertThat(AuditTrail.drain()).containsEntry("roles", "none->3,4");
    }

    @Test
    void aCatalogThatIsNoLongerEnabledRevokesItsMenusAndButtons() {
        // The mapper only returns enabled rows, so a disabled catalog is simply absent while its
        // menus (and their buttons) still point at its id. Nothing below it may stay effective.
        when(mapper.selectList(any())).thenReturn(List.of(
                menu(2L, 1L, "SystemUser", "/system/user", "system:user:read"),
                button(3L, 2L, "UserCreate", "system:user:create"),
                menu(4L, 1L, "SystemRole", "/system/role", "system:role:read")));
        when(authorities.isAdmin(USER_ID)).thenReturn(true);

        assertThat(service.codesFor(USER_ID)).isEmpty();

        when(authorities.isAdmin(USER_ID)).thenReturn(false);
        when(authorities.permissionCodes(USER_ID))
                .thenReturn(List.of("system:user:read", "system:user:create", "system:role:read"));

        assertThat(service.codesFor(USER_ID)).isEmpty();
        assertThat(service.routesFor(USER_ID)).isEmpty();
        assertThat(service.homePathFor(USER_ID)).isEqualTo("/");
    }

    @Test
    void aMenuThatIsNoLongerEnabledRevokesItsButtons() {
        when(mapper.selectList(any())).thenReturn(List.of(
                catalog(1L, "System", "/system", "system:read"),
                menu(2L, 1L, "SystemUser", "/system/user", "system:user:read"),
                button(3L, 2L, "UserCreate", "system:user:create"),
                // Menu 4 is disabled and therefore absent; its button is still enabled.
                button(5L, 4L, "RoleAssign", "system:role:assign")));
        when(authorities.isAdmin(USER_ID)).thenReturn(true);

        assertThat(service.codesFor(USER_ID))
                .containsExactlyInAnyOrder("system:read", "system:user:read", "system:user:create");

        when(authorities.isAdmin(USER_ID)).thenReturn(false);
        when(authorities.permissionCodes(USER_ID))
                .thenReturn(List.of("system:read", "system:user:read", "system:user:create",
                        "system:role:assign"));

        assertThat(service.codesFor(USER_ID))
                .containsExactlyInAnyOrder("system:read", "system:user:read", "system:user:create");
        assertThat(service.routesFor(USER_ID)).extracting(RouteVO::path).containsExactly("/system");
    }

    @Test
    void updateRecordsTheFieldsItChanged() {
        SysPermission node = menu(2L, 1L, "SystemUser", "/system/user", "system:user:read");
        node.setTitle("用户管理");
        when(mapper.selectById(2L)).thenReturn(node);
        when(mapper.selectById(1L)).thenReturn(catalog(1L, "System", "/system", "system:read"));
        when(mapper.selectCount(any())).thenReturn(0L);
        AuditTrail.drain();

        service.update(2L, new PermissionRequest(
                1L, PermissionType.MENU, "SystemUser", "/system/user", "/system/user/index",
                null, "system:user:read", "账号管理", null, 20,
                PermissionStatus.DISABLED, false, true));

        assertThat(AuditTrail.drain())
                .containsEntry("title", "用户管理->账号管理")
                .containsEntry("sort", "10->20")
                .containsEntry("status", "ENABLED->DISABLED")
                .containsEntry("visible", "true->false")
                .containsEntry("keepAlive", "false->true")
                .doesNotContainKeys("parentId", "type", "name", "path", "component", "code");
    }

    @Test
    void updatingABuiltInButtonIgnoresThePresentationFieldsItCannotCarry() {
        SysPermission node = builtIn(button(3L, 2L, "UserCreate", "system:user:create"));
        when(mapper.selectById(3L)).thenReturn(node);
        when(mapper.selectById(2L))
                .thenReturn(menu(2L, 1L, "SystemUser", "/system/user", "system:user:read"));
        when(mapper.selectCount(any())).thenReturn(0L);

        PermissionVO updated = service.update(3L, new PermissionRequest(
                2L, PermissionType.BUTTON, "UserCreate", null, null,
                "/system/user", "system:user:create", "新建用户", "lucide:plus", 10,
                PermissionStatus.ENABLED, false, true));

        // A button has no route of its own, so redirect/icon/keep-alive are dropped rather than
        // stored and later handed to vben as if it were a page.
        assertThat(updated.redirect()).isNull();
        assertThat(updated.icon()).isNull();
        assertThat(updated.keepAlive()).isFalse();
        assertThat(updated.visible()).isTrue();
        assertThat(updated.title()).isEqualTo("新建用户");
    }

    // --- fixtures --------------------------------------------------------------

    private static List<SysPermission> sampleTree() {
        return List.of(
                catalog(1L, "System", "/system", "system:read"),
                menu(2L, 1L, "SystemUser", "/system/user", "system:user:read"),
                button(3L, 2L, "UserCreate", "system:user:create"),
                menu(4L, 1L, "SystemRole", "/system/role", "system:role:read"),
                button(5L, 4L, "RoleAssign", "system:role:assign"));
    }

    private static SysPermission catalog(Long id, String name, String path, String code) {
        return node(id, null, PermissionType.CATALOG, name, path, null, code);
    }

    private static SysPermission menu(Long id, Long parentId, String name, String path, String code) {
        return node(id, parentId, PermissionType.MENU, name, path, path + "/index", code);
    }

    private static SysPermission button(Long id, Long parentId, String name, String code) {
        return node(id, parentId, PermissionType.BUTTON, name, null, null, code);
    }

    private static SysPermission node(Long id, Long parentId, PermissionType type, String name,
                                      String path, String component, String code) {
        SysPermission node = new SysPermission();
        node.setId(id);
        node.setParentId(parentId);
        node.setType(type);
        node.setName(name);
        node.setPath(path);
        node.setComponent(component);
        node.setCode(code);
        node.setTitle(name);
        node.setSort(10);
        node.setStatus(PermissionStatus.ENABLED);
        node.setVisible(true);
        node.setKeepAlive(false);
        node.setBuiltIn(false);
        return node;
    }

    private static SysPermission builtIn(SysPermission node) {
        node.setBuiltIn(true);
        return node;
    }
}
