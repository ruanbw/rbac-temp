package com.rbac.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.rbac.common.audit.Audited;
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
import com.rbac.service.PermissionService;
import com.rbac.service.RbacAuthorities;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * {@inheritDoc}
 * <p>
 * The tree is small (tens of rows), so it is read whole and nested in memory instead of with
 * recursive SQL. Writes are guarded here rather than in the controller: the invariants — a menu
 * under a catalog, a button under a menu, unique route name and code, no moving a node under its
 * own descendant — are properties of the tree itself.
 */
@Service
public class PermissionServiceImpl implements PermissionService {

    private final SysPermissionMapper permissionMapper;
    private final SysRolePermissionMapper rolePermissionMapper;
    private final RbacAuthorities authorities;
    private final Clock clock;

    public PermissionServiceImpl(SysPermissionMapper permissionMapper,
                                 SysRolePermissionMapper rolePermissionMapper,
                                 RbacAuthorities authorities, Clock clock) {
        this.permissionMapper = permissionMapper;
        this.rolePermissionMapper = rolePermissionMapper;
        this.authorities = authorities;
        this.clock = clock;
    }

    @Override
    public List<PermissionVO> tree() {
        return nest(orderedNodes(), null);
    }

    @Override
    public PermissionVO get(Long id) {
        return toVO(require(id), List.of());
    }

    @Override
    @Transactional
    @Audited(action = "permission.create", targetType = "permission", targetIdFromResult = true)
    public PermissionVO create(PermissionRequest request) {
        validateHierarchy(request, null);
        requireUniqueName(request.name(), null);
        requireUniqueCode(request.code(), null);
        if (request.type() != PermissionType.BUTTON) {
            requireUniquePath(request.path(), null);
        }
        SysPermission entity = new SysPermission();
        apply(entity, request);
        entity.setBuiltIn(false);
        OffsetDateTime now = OffsetDateTime.now(clock);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        permissionMapper.insert(entity);
        return get(entity.getId());
    }

    @Override
    @Transactional
    @Audited(action = "permission.update", targetType = "permission", recordChanges = true)
    public PermissionVO update(Long id, PermissionRequest request) {
        SysPermission existing = require(id);
        boolean builtIn = Boolean.TRUE.equals(existing.getBuiltIn());
        if (builtIn && structureChanged(existing, request)) {
            throw new BizException(BizCode.BUILTIN_PERMISSION_IMMUTABLE,
                    "Built-in permission node only allows changing its title, icon, sort, "
                            + "visibility, status, keep-alive and redirect: " + existing.getCode());
        }
        if (!Objects.equals(existing.getType(), request.type()) && hasChildren(id)) {
            throw new BizException(BizCode.PERMISSION_HIERARCHY_INVALID,
                    "A node with children cannot change its type");
        }
        validateHierarchy(request, id);
        requireUniqueName(request.name(), id);
        requireUniqueCode(request.code(), id);
        if (request.type() != PermissionType.BUTTON) {
            requireUniquePath(request.path(), id);
        }
        // Captured before the write: apply() normalizes the request in place, so the "before"
        // values are only comparable as a copy.
        Snapshot before = Snapshot.of(existing);
        if (builtIn) {
            applyPresentation(existing, request);
        } else {
            apply(existing, request);
        }
        before.recordAgainst(existing);
        existing.setUpdatedAt(OffsetDateTime.now(clock));
        writeAll(existing);
        return get(id);
    }

    @Override
    @Transactional
    @Audited(action = "permission.delete", targetType = "permission", recordChanges = true)
    public void delete(Long id) {
        SysPermission existing = require(id);
        if (Boolean.TRUE.equals(existing.getBuiltIn())) {
            throw new BizException(BizCode.BUILTIN_PERMISSION_IMMUTABLE,
                    "Built-in permission node cannot be deleted: " + existing.getCode());
        }
        if (hasChildren(id)) {
            throw new BizException(BizCode.PERMISSION_HAS_CHILDREN,
                    "Delete the child nodes first");
        }
        // sys_role_permission.permission_id is ON DELETE CASCADE, so role assignments go with it.
        // Record the blast radius first: after the delete those rows are gone.
        List<Long> affectedRoles = rolePermissionMapper.selectRoleIdsByPermissionId(id);
        if (!affectedRoles.isEmpty()) {
            AuditTrail.change("roles", "none", affectedRoles.stream()
                    .map(String::valueOf)
                    .collect(Collectors.joining(",")));
        }
        permissionMapper.deleteById(id);
    }

    @Override
    public List<String> codesFor(Long userId) {
        List<String> enabled = enabledCodes();
        if (authorities.isAdmin(userId)) {
            return enabled;
        }
        Set<String> enabledSet = new HashSet<>(enabled);
        return authorities.permissionCodes(userId).stream()
                .filter(enabledSet::contains)
                .distinct()
                .toList();
    }

    @Override
    public List<RouteVO> routesFor(Long userId) {
        Set<String> granted = new HashSet<>(codesFor(userId));
        List<SysPermission> nodes = enabledNodes();
        Map<Long, SysPermission> catalogs = new LinkedHashMap<>();
        Map<Long, List<RouteVO>> menusByCatalog = new LinkedHashMap<>();
        for (SysPermission node : nodes) {
            if (node.getType() == PermissionType.CATALOG) {
                catalogs.put(node.getId(), node);
            }
        }
        for (SysPermission node : nodes) {
            if (node.getType() != PermissionType.MENU || node.getCode() == null
                    || !granted.contains(node.getCode()) || !catalogs.containsKey(node.getParentId())) {
                continue;
            }
            menusByCatalog.computeIfAbsent(node.getParentId(), key -> new ArrayList<>())
                    .add(toRoute(node, null, List.of()));
        }
        List<RouteVO> routes = new ArrayList<>();
        catalogs.forEach((id, catalog) -> {
            List<RouteVO> children = menusByCatalog.get(id);
            if (children != null && !children.isEmpty()) {
                routes.add(toRoute(catalog, catalog.getRedirect(), children));
            }
        });
        return routes;
    }

    @Override
    public String homePathFor(Long userId) {
        String path = firstMenuPath(routesFor(userId));
        return path == null ? "/" : path;
    }

    // --- tree assembly ---------------------------------------------------------

    private static String firstMenuPath(List<RouteVO> routes) {
        for (RouteVO route : routes) {
            if (route.children() != null) {
                String childPath = firstMenuPath(route.children());
                if (childPath != null) {
                    return childPath;
                }
            }
            if (route.component() != null && route.path() != null) {
                return route.path();
            }
        }
        return null;
    }

    private static List<PermissionVO> nest(List<SysPermission> nodes, Long parentId) {
        List<PermissionVO> result = new ArrayList<>();
        for (SysPermission node : nodes) {
            if (Objects.equals(node.getParentId(), parentId)) {
                result.add(toVO(node, nest(nodes, node.getId())));
            }
        }
        return result;
    }

    private static PermissionVO toVO(SysPermission node, List<PermissionVO> children) {
        return new PermissionVO(
                node.getId(),
                node.getParentId(),
                node.getType(),
                node.getName(),
                node.getPath(),
                node.getComponent(),
                node.getRedirect(),
                node.getCode(),
                node.getTitle(),
                node.getIcon(),
                node.getSort(),
                node.getStatus(),
                node.getVisible(),
                node.getKeepAlive(),
                node.getBuiltIn(),
                node.getCreatedAt(),
                node.getUpdatedAt(),
                children);
    }

    private static RouteVO toRoute(SysPermission node, String redirect, List<RouteVO> children) {
        RouteVO.RouteMetaVO meta = new RouteVO.RouteMetaVO(
                node.getTitle(),
                node.getIcon(),
                node.getSort(),
                !Boolean.TRUE.equals(node.getVisible()),
                Boolean.TRUE.equals(node.getKeepAlive()));
        return new RouteVO(node.getName(), node.getPath(), node.getComponent(), redirect, meta, children);
    }

    // --- reads -----------------------------------------------------------------

    private List<SysPermission> orderedNodes() {
        return permissionMapper.selectList(Wrappers.<SysPermission>lambdaQuery()
                .orderByAsc(SysPermission::getSort)
                .orderByAsc(SysPermission::getId));
    }

    /**
     * The enabled nodes that are still effectively active: a node inherits the status of its
     * ancestors. Disabling a menu therefore also revokes its buttons, and disabling a catalog
     * revokes everything below it — the interceptor must not accept a code the UI can no longer
     * reach. The source order (sort, id) is preserved.
     */
    private List<SysPermission> enabledNodes() {
        List<SysPermission> enabled = permissionMapper.selectList(Wrappers.<SysPermission>lambdaQuery()
                .eq(SysPermission::getStatus, PermissionStatus.ENABLED)
                .orderByAsc(SysPermission::getSort)
                .orderByAsc(SysPermission::getId));
        Set<Long> liveCatalogs = enabled.stream()
                .filter(node -> node.getType() == PermissionType.CATALOG && node.getParentId() == null)
                .map(SysPermission::getId)
                .collect(Collectors.toSet());
        Set<Long> liveMenus = enabled.stream()
                .filter(node -> node.getType() == PermissionType.MENU
                        && liveCatalogs.contains(node.getParentId()))
                .map(SysPermission::getId)
                .collect(Collectors.toSet());
        return enabled.stream()
                .filter(node -> switch (node.getType()) {
                    case CATALOG -> node.getParentId() == null;
                    case MENU -> liveCatalogs.contains(node.getParentId());
                    case BUTTON -> liveMenus.contains(node.getParentId());
                })
                .toList();
    }

    private List<String> enabledCodes() {
        return enabledNodes().stream()
                .map(SysPermission::getCode)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    private SysPermission require(Long id) {
        SysPermission node = id == null ? null : permissionMapper.selectById(id);
        if (node == null) {
            throw new BizException(BizCode.PERMISSION_NOT_FOUND, "Permission node not found: " + id);
        }
        return node;
    }

    private boolean hasChildren(Long id) {
        return permissionMapper.selectCount(Wrappers.<SysPermission>lambdaQuery()
                .eq(SysPermission::getParentId, id)) > 0;
    }

    // --- writes ----------------------------------------------------------------

    /**
     * The fields an update may change, captured before the write so the audit entry can name what
     * actually moved. A button carries no route of its own and is never hidden or cached, and a
     * catalog is not a page; both halves of the write path ({@link #apply} for custom nodes,
     * {@link #applyPresentation} for built-in ones) normalize to the same shape.
     */
    private record Snapshot(Long parentId, PermissionType type, String name, String path,
                            String component, String redirect, String code, String title,
                            String icon, Integer sort, PermissionStatus status, Boolean visible,
                            Boolean keepAlive) {

        static Snapshot of(SysPermission node) {
            return new Snapshot(node.getParentId(), node.getType(), node.getName(), node.getPath(),
                    node.getComponent(), node.getRedirect(), node.getCode(), node.getTitle(),
                    node.getIcon(), node.getSort(), node.getStatus(), node.getVisible(),
                    node.getKeepAlive());
        }

        /** {@code AuditTrail.change} skips a field whose value did not change. */
        void recordAgainst(SysPermission node) {
            AuditTrail.change("parentId", parentId, node.getParentId());
            AuditTrail.change("type", type, node.getType());
            AuditTrail.change("name", name, node.getName());
            AuditTrail.change("path", path, node.getPath());
            AuditTrail.change("component", component, node.getComponent());
            AuditTrail.change("redirect", redirect, node.getRedirect());
            AuditTrail.change("code", code, node.getCode());
            AuditTrail.change("title", title, node.getTitle());
            AuditTrail.change("icon", icon, node.getIcon());
            AuditTrail.change("sort", sort, node.getSort());
            AuditTrail.change("status", status, node.getStatus());
            AuditTrail.change("visible", visible, node.getVisible());
            AuditTrail.change("keepAlive", keepAlive, node.getKeepAlive());
        }
    }

    private void apply(SysPermission entity, PermissionRequest request) {
        PermissionType type = request.type();
        boolean button = type == PermissionType.BUTTON;
        entity.setParentId(request.parentId());
        entity.setType(type);
        entity.setName(request.name().trim());
        entity.setPath(button ? null : trimToNull(request.path()));
        entity.setComponent(type == PermissionType.MENU ? trimToNull(request.component()) : null);
        entity.setRedirect(button ? null : trimToNull(request.redirect()));
        entity.setCode(trimToNull(request.code()));
        entity.setTitle(request.title().trim());
        entity.setIcon(button ? null : trimToNull(request.icon()));
        entity.setSort(request.sort() == null ? 0 : request.sort());
        entity.setStatus(request.status() == null ? PermissionStatus.ENABLED : request.status());
        entity.setVisible(button || !Boolean.FALSE.equals(request.visible()));
        entity.setKeepAlive(type == PermissionType.MENU && Boolean.TRUE.equals(request.keepAlive()));
    }

    /** The fields a built-in node must keep: everything that decides what the node *is*. */
    private static boolean structureChanged(SysPermission existing, PermissionRequest request) {
        return !Objects.equals(existing.getParentId(), request.parentId())
                || existing.getType() != request.type()
                || !Objects.equals(existing.getName(), request.name().trim())
                || !samePath(existing.getPath(), request.path())
                || !samePath(existing.getComponent(), request.component())
                || !samePath(existing.getCode(), request.code());
    }

    private static boolean samePath(String current, String requested) {
        return Objects.equals(current, trimToNull(requested));
    }

    /** Built-in nodes are seeded by SQL, but an operator may still relabel or reorder them. */
    private void applyPresentation(SysPermission entity, PermissionRequest request) {
        // A built-in node keeps its type (structureChanged guarantees request.type() matches), but
        // the presentation fields are normalized exactly like the custom-node path.
        PermissionType type = entity.getType();
        boolean button = type == PermissionType.BUTTON;
        entity.setRedirect(button ? null : trimToNull(request.redirect()));
        entity.setTitle(request.title().trim());
        entity.setIcon(button ? null : trimToNull(request.icon()));
        entity.setSort(request.sort() == null ? 0 : request.sort());
        entity.setStatus(request.status() == null ? PermissionStatus.ENABLED : request.status());
        entity.setVisible(button || !Boolean.FALSE.equals(request.visible()));
        entity.setKeepAlive(type == PermissionType.MENU && Boolean.TRUE.equals(request.keepAlive()));
    }

    /**
     * Writes every column, nulls included: switching a menu to a button has to clear its component,
     * and {@code updateById} would silently keep the old value.
     */
    private void writeAll(SysPermission node) {
        permissionMapper.update(null, Wrappers.<SysPermission>lambdaUpdate()
                .eq(SysPermission::getId, node.getId())
                .set(SysPermission::getParentId, node.getParentId())
                .set(SysPermission::getType, node.getType())
                .set(SysPermission::getName, node.getName())
                .set(SysPermission::getPath, node.getPath())
                .set(SysPermission::getComponent, node.getComponent())
                .set(SysPermission::getRedirect, node.getRedirect())
                .set(SysPermission::getCode, node.getCode())
                .set(SysPermission::getTitle, node.getTitle())
                .set(SysPermission::getIcon, node.getIcon())
                .set(SysPermission::getSort, node.getSort())
                .set(SysPermission::getStatus, node.getStatus())
                .set(SysPermission::getVisible, node.getVisible())
                .set(SysPermission::getKeepAlive, node.getKeepAlive())
                .set(SysPermission::getUpdatedAt, node.getUpdatedAt()));
    }

    // --- invariants ------------------------------------------------------------

    private void validateHierarchy(PermissionRequest request, Long id) {
        PermissionType type = request.type();
        Long parentId = request.parentId();
        switch (type) {
            case CATALOG -> {
                if (parentId != null) {
                    throw new BizException(BizCode.PERMISSION_HIERARCHY_INVALID,
                            "A catalog must not have a parent");
                }
                requireNotBlank(request.path(), BizCode.PERMISSION_PATH_REQUIRED, "A catalog needs a path");
                // The schema lets a role grant the group itself, so every node carries a code.
                requireNotBlank(request.code(), BizCode.PERMISSION_CODE_REQUIRED, "A catalog needs a code");
            }
            case MENU -> {
                SysPermission parent = requireParent(parentId, PermissionType.CATALOG,
                        "A menu must belong to a catalog");
                checkNoCycle(id, parent);
                requireNotBlank(request.path(), BizCode.PERMISSION_PATH_REQUIRED, "A menu needs a path");
                requireNotBlank(request.component(), BizCode.PERMISSION_COMPONENT_REQUIRED,
                        "A menu needs a component");
                requireNotBlank(request.code(), BizCode.PERMISSION_CODE_REQUIRED, "A menu needs a code");
            }
            case BUTTON -> {
                SysPermission parent = requireParent(parentId, PermissionType.MENU,
                        "A button must belong to a menu");
                checkNoCycle(id, parent);
                requireNotBlank(request.code(), BizCode.PERMISSION_CODE_REQUIRED, "A button needs a code");
            }
        }
    }

    private SysPermission requireParent(Long parentId, PermissionType expected, String message) {
        if (parentId == null) {
            throw new BizException(BizCode.PERMISSION_HIERARCHY_INVALID, message);
        }
        SysPermission parent = permissionMapper.selectById(parentId);
        if (parent == null || parent.getType() != expected) {
            throw new BizException(BizCode.PERMISSION_HIERARCHY_INVALID, message);
        }
        return parent;
    }

    private void checkNoCycle(Long id, SysPermission parent) {
        if (id == null) {
            return;
        }
        SysPermission cursor = parent;
        Set<Long> visited = new HashSet<>();
        while (cursor != null && visited.add(cursor.getId())) {
            if (Objects.equals(cursor.getId(), id)) {
                throw new BizException(BizCode.PERMISSION_HIERARCHY_INVALID,
                        "A node cannot be moved under its own descendant");
            }
            cursor = cursor.getParentId() == null ? null : permissionMapper.selectById(cursor.getParentId());
        }
    }

    private void requireUniqueName(String name, Long excludeId) {
        String value = trimToNull(name);
        if (value == null) {
            return;
        }
        long count = permissionMapper.selectCount(Wrappers.<SysPermission>lambdaQuery()
                .eq(SysPermission::getName, value)
                .ne(excludeId != null, SysPermission::getId, excludeId));
        if (count > 0) {
            throw new BizException(BizCode.PERMISSION_NAME_TAKEN, "Permission name already exists: " + value);
        }
    }

    /**
     * Route paths must stay unique: vben turns each node into a route, and two routes sharing a
     * path make navigation land on whichever one the router matched first.
     */
    private void requireUniquePath(String path, Long excludeId) {
        String value = trimToNull(path);
        if (value == null) {
            return;
        }
        long count = permissionMapper.selectCount(Wrappers.<SysPermission>lambdaQuery()
                .eq(SysPermission::getPath, value)
                .ne(excludeId != null, SysPermission::getId, excludeId));
        if (count > 0) {
            throw new BizException(BizCode.PERMISSION_PATH_TAKEN, "Permission path already exists: " + value);
        }
    }

    private void requireUniqueCode(String code, Long excludeId) {
        String value = trimToNull(code);
        if (value == null) {
            return;
        }
        long count = permissionMapper.selectCount(Wrappers.<SysPermission>lambdaQuery()
                .eq(SysPermission::getCode, value)
                .ne(excludeId != null, SysPermission::getId, excludeId));
        if (count > 0) {
            throw new BizException(BizCode.PERMISSION_CODE_TAKEN, "Permission code already exists: " + value);
        }
    }

    private static void requireNotBlank(String value, BizCode code, String message) {
        if (value == null || value.isBlank()) {
            throw new BizException(code, message);
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
