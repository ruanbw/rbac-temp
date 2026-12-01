package com.rbac.service;

import com.rbac.entity.rbac.dto.PermissionRequest;
import com.rbac.entity.rbac.vo.PermissionVO;
import com.rbac.entity.rbac.vo.RouteVO;

import java.util.List;

/**
 * The permission tree: the vben menu, its routes and the codes {@code @SaCheckPermission} checks.
 * <p>
 * One table serves all three so they cannot drift apart — a menu that exists in the sidebar is a
 * route that resolves, and a button that is shown is a code the API accepts. Built-in nodes are
 * seeded and immutable; everything else is managed through this service.
 */
public interface PermissionService {

    /** The full tree, buttons included, ordered by {@code sort} then id. */
    List<PermissionVO> tree();

    /** One node without children. */
    PermissionVO get(Long id);

    PermissionVO create(PermissionRequest request);

    PermissionVO update(Long id, PermissionRequest request);

    /** Deletes a leaf node; a node with children is refused. */
    void delete(Long id);

    /**
     * Every code the user effectively holds. {@code ADMIN} gets every enabled code instead of the
     * {@code "*"} wildcard, because the frontend's {@code v-access} directive compares strings and
     * would not understand a wildcard.
     */
    List<String> codesFor(Long userId);

    /** The route tree vben's backend access mode consumes; catalogs and menus only. */
    List<RouteVO> routesFor(Long userId);

    /** The first page the user can open, used as vben's post-login landing page. */
    String homePathFor(Long userId);
}
