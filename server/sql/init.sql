-- Initial schema for the RBAC base project (MySQL 8.0.16+).
--
-- This is THE schema. There is no migration chain on purpose: this repository is a base
-- (a starting point for derived projects), not a service with a history of deployments to
-- preserve. When the structure changes, edit this file and rebuild the database:
--
--     mysql -u root -p rbac < sql/init.sql
--
-- A derived project that starts keeping data across releases should introduce a migration tool
-- at that point, taking this file as its first version. Until then, a second copy of the schema
-- would only be a place for the two to drift apart.
--
-- The database and the schema-owner account are created separately; see README.md. This file
-- also creates the DML-only application account (idempotent). Nightly audit retention is
-- documented at the bottom but is deliberately never executed by initialization.
-- MySQL 8.0.16+ is required so CHECK constraints are actually enforced. The JDBC URL must use
-- UTC (connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true) because TIMESTAMP stores
-- instants, not local wall-clock values.

SET NAMES utf8mb4;

-- ---------------------------------------------------------------------------
-- sys_user
-- ---------------------------------------------------------------------------
-- State columns are VARCHAR plus CHECK rather than MySQL ENUM: adding a label later does not
-- rebuild the table, and the application binds Java enum names as strings. A case-sensitive
-- collation keeps the CHECK and the generated unique key honest. SchemaVocabularyTest keeps
-- every CHECK list below in sync with the Java enum that names it.
CREATE TABLE IF NOT EXISTS sys_user (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    username      VARCHAR(64)  COLLATE utf8mb4_0900_as_cs NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    nickname      VARCHAR(64)  NOT NULL DEFAULT '',
    status        VARCHAR(16)  COLLATE utf8mb4_0900_as_cs NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED = may sign in, DISABLED = blocked',
    deleted       SMALLINT     NOT NULL DEFAULT 0 COMMENT '0 = active, 1 = soft-deleted',
    -- MySQL has no partial indexes: the generated column is NULL for deleted rows, and MySQL
    -- allows multiple NULLs in a unique index. That preserves "reuse a deleted username".
    username_active VARCHAR(64) COLLATE utf8mb4_0900_as_cs
        GENERATED ALWAYS AS (CASE WHEN deleted = 0 THEN username ELSE NULL END) STORED,
    created_at    TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    UNIQUE KEY uq_sys_user_username_active (username_active),
    -- Stored lowercase, and shaped like the rule the API enforces (3-32 characters, starting with
    -- a letter or digit). The API validates first; this is the last line of defence for rows that
    -- arrive some other way. 'c' forces case-sensitive regex matching.
    CONSTRAINT ck_sys_user_username CHECK (
        username = LOWER(username)
        AND REGEXP_LIKE(username, '^[a-z0-9][a-z0-9_.-]{2,31}$', 'c')),
    CONSTRAINT ck_sys_user_deleted CHECK (deleted IN (0, 1)),
    CONSTRAINT ck_sys_user_status CHECK (status IN ('ENABLED', 'DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ---------------------------------------------------------------------------
-- sys_role
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_role (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    code        VARCHAR(32)  COLLATE utf8mb4_0900_as_cs NOT NULL,
    name        VARCHAR(64)  NOT NULL,
    description VARCHAR(255) NOT NULL DEFAULT '',
    status      VARCHAR(16)  COLLATE utf8mb4_0900_as_cs NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED = permissions apply, DISABLED = suspended',
    built_in    BOOLEAN      NOT NULL DEFAULT FALSE COMMENT '1 = shipped with the code, 0 = created by an operator',
    deleted     SMALLINT     NOT NULL DEFAULT 0 COMMENT '0 = active, 1 = soft-deleted',
    code_active VARCHAR(32)  COLLATE utf8mb4_0900_as_cs
        GENERATED ALWAYS AS (CASE WHEN deleted = 0 THEN code ELSE NULL END) STORED,
    created_at  TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at  TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    UNIQUE KEY uq_sys_role_code_active (code_active),
    CONSTRAINT ck_sys_role_code CHECK (REGEXP_LIKE(code, '^[A-Z][A-Z0-9_]{0,31}$', 'c')),
    CONSTRAINT ck_sys_role_deleted CHECK (deleted IN (0, 1)),
    CONSTRAINT ck_sys_role_status CHECK (status IN ('ENABLED', 'DISABLED')),
    CONSTRAINT ck_sys_role_built_in CHECK (built_in IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ---------------------------------------------------------------------------
-- sys_permission
-- ---------------------------------------------------------------------------
-- One row per node of the menu tree the admin UI renders: a CATALOG groups menus, a MENU is a
-- routable page, a BUTTON is an action inside a page. The shape is vben's: `name` becomes the
-- route name, `path` the URL, `component` the view file, and `code` the permission string that
-- v-access:code compares against. Built-in rows are owned by the code: their structure
-- (parent, type, name, path, component, code) is fixed, while title, icon, sort, visibility,
-- status, keep-alive and redirect stay editable (PermissionServiceImpl enforces that; `built_in`
-- marks them).
-- PermissionCodesTest keeps the seeded codes in sync with PermissionCodes.ALL.
CREATE TABLE IF NOT EXISTS sys_permission (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    parent_id  BIGINT       NULL,
    type       VARCHAR(16)  COLLATE utf8mb4_0900_as_cs NOT NULL COMMENT 'CATALOG, MENU or BUTTON',
    name       VARCHAR(64)  COLLATE utf8mb4_0900_as_cs NOT NULL,
    path       VARCHAR(128) NULL,
    component  VARCHAR(128) NULL,
    redirect   VARCHAR(128) NULL,
    code       VARCHAR(64)  COLLATE utf8mb4_0900_as_cs NULL,
    title      VARCHAR(64)  NOT NULL,
    icon       VARCHAR(64)  NULL,
    sort       INT          NOT NULL DEFAULT 0,
    status     VARCHAR(16)  COLLATE utf8mb4_0900_as_cs NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED or DISABLED',
    visible    TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '1 = shown in the sidebar, 0 = hidden',
    keep_alive TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '1 = keep the page alive, 0 = recreate it',
    built_in   TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '1 = structure owned by the code, 0 = editable',
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    UNIQUE KEY uq_sys_permission_name (name),
    UNIQUE KEY uq_sys_permission_code (code),
    -- Every catalog and menu becomes a route, so two nodes must not share a path. BUTTON rows
    -- carry no path, and InnoDB allows repeated NULLs in a unique index.
    UNIQUE KEY uq_sys_permission_path (path),
    KEY idx_sys_permission_parent (parent_id, sort),
    -- RESTRICT, not CASCADE: a node with children is never deleted, so the database refuses
    -- what the service already rejects instead of silently dropping a subtree.
    CONSTRAINT fk_sys_permission_parent FOREIGN KEY (parent_id)
        REFERENCES sys_permission (id) ON DELETE RESTRICT,
    CONSTRAINT ck_sys_permission_type CHECK (type IN ('CATALOG', 'MENU', 'BUTTON')),
    CONSTRAINT ck_sys_permission_status CHECK (status IN ('ENABLED', 'DISABLED')),
    -- BOOLEAN is only an alias for TINYINT(1): without a CHECK the column also accepts 2 or -1.
    CONSTRAINT ck_sys_permission_flags CHECK (
        visible IN (0, 1) AND keep_alive IN (0, 1) AND built_in IN (0, 1)),
    CONSTRAINT ck_sys_permission_code CHECK (
        code IS NULL OR REGEXP_LIKE(code, '^[a-z][a-z0-9:_-]*$', 'c')),
    -- Each type has exactly one shape: a catalog is a top-level group with a path, a menu hangs
    -- under a catalog and needs a path, a component and a code, a button hangs under a menu and
    -- carries only a code. Every node also owns a code, so a role can grant the group itself.
    CONSTRAINT ck_sys_permission_shape CHECK (
        (type = 'CATALOG' AND parent_id IS NULL AND path IS NOT NULL
            AND component IS NULL AND code IS NOT NULL)
        OR (type = 'MENU' AND parent_id IS NOT NULL AND path IS NOT NULL
            AND component IS NOT NULL AND code IS NOT NULL)
        OR (type = 'BUTTON' AND parent_id IS NOT NULL AND path IS NULL
            AND component IS NULL AND code IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ---------------------------------------------------------------------------
-- sys_user_role
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_user_role (
    user_id    BIGINT      NOT NULL,
    role_id    BIGINT      NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    PRIMARY KEY (user_id, role_id),
    -- The primary key covers user_id -> roles; this covers role_id -> users.
    KEY idx_sys_user_role_role_id (role_id),
    CONSTRAINT fk_sys_user_role_user FOREIGN KEY (user_id)
        REFERENCES sys_user (id) ON DELETE CASCADE,
    CONSTRAINT fk_sys_user_role_role FOREIGN KEY (role_id)
        REFERENCES sys_role (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ---------------------------------------------------------------------------
-- sys_role_permission
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_role_permission (
    role_id       BIGINT      NOT NULL,
    permission_id BIGINT      NOT NULL,
    created_at    TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    PRIMARY KEY (role_id, permission_id),
    -- The primary key covers role_id -> permissions; this covers permission_id -> roles.
    KEY idx_sys_role_permission_permission_id (permission_id),
    CONSTRAINT fk_sys_role_permission_role FOREIGN KEY (role_id)
        REFERENCES sys_role (id) ON DELETE CASCADE,
    CONSTRAINT fk_sys_role_permission_permission FOREIGN KEY (permission_id)
        REFERENCES sys_permission (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ---------------------------------------------------------------------------
-- sys_admin_guard
-- ---------------------------------------------------------------------------
-- MySQL has no transaction-level advisory lock. A single locked row does the same job:
-- SELECT ... FOR UPDATE is released by COMMIT/ROLLBACK, and every admin-count decision
-- serialises on the same row.
CREATE TABLE IF NOT EXISTS sys_admin_guard (
    id TINYINT UNSIGNED NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT ck_sys_admin_guard_id CHECK (id = 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ---------------------------------------------------------------------------
-- Seed: built-in roles, the permission catalog, and the admin guard row
-- ---------------------------------------------------------------------------
-- Idempotent, so re-running this file against a populated database is harmless.
-- Keep the permission list in sync with PermissionCodes.ALL; PermissionCodesTest enforces it.
INSERT INTO sys_role (code, name, description, status, built_in) VALUES
    ('ADMIN', '管理员', '内置超级管理员，拥有全部权限', 'ENABLED', TRUE),
    ('USER',  '普通用户', '内置普通用户，只能访问自己的信息', 'ENABLED', TRUE)
ON DUPLICATE KEY UPDATE id = id;

-- The built-in tree. Ids are explicit so a derived project can reference them; the route tree
-- the admin UI receives is generated from these rows, filtered by what the role was granted.
-- Keep the codes in sync with PermissionCodes.ALL (PermissionCodesTest enforces it).
INSERT INTO sys_permission
    (id, parent_id, type, name, path, component, code, title, icon, sort, built_in) VALUES
    (1,  NULL, 'CATALOG', 'System',            '/system',             NULL,                   'system:read',                 '系统管理', 'lucide:settings',    100, TRUE),
    (2,  1,    'MENU',    'SystemUser',        '/system/user',        '/system/user/index',    'system:user:read',            '用户管理', 'lucide:users',        10, TRUE),
    (3,  2,    'BUTTON',  'UserCreate',        NULL,                  NULL,                   'system:user:create',          '新建用户', NULL,                  10, TRUE),
    (4,  2,    'BUTTON',  'UserUpdate',        NULL,                  NULL,                   'system:user:update',          '编辑用户', NULL,                  20, TRUE),
    (5,  2,    'BUTTON',  'UserDelete',        NULL,                  NULL,                   'system:user:delete',          '删除用户', NULL,                  30, TRUE),
    (6,  2,    'BUTTON',  'UserResetPassword', NULL,                  NULL,                   'system:user:reset-password',  '重置密码', NULL,                  40, TRUE),
    (7,  1,    'MENU',    'SystemRole',        '/system/role',        '/system/role/index',    'system:role:read',            '角色管理', 'lucide:shield-check', 20, TRUE),
    (8,  7,    'BUTTON',  'RoleCreate',        NULL,                  NULL,                   'system:role:create',          '新建角色', NULL,                  10, TRUE),
    (9,  7,    'BUTTON',  'RoleUpdate',        NULL,                  NULL,                   'system:role:update',          '编辑角色', NULL,                  20, TRUE),
    (10, 7,    'BUTTON',  'RoleDelete',        NULL,                  NULL,                   'system:role:delete',          '删除角色', NULL,                  30, TRUE),
    (11, 7,    'BUTTON',  'RoleAssign',        NULL,                  NULL,                   'system:role:assign',          '分配权限', NULL,                  40, TRUE),
    (12, 1,    'MENU',    'SystemPermission',  '/system/permission',  '/system/permission/index', 'system:permission:read',   '权限管理', 'lucide:list-tree',    30, TRUE),
    (13, 12,   'BUTTON',  'PermissionCreate',  NULL,                  NULL,                   'system:permission:create',    '新建权限节点', NULL,              10, TRUE),
    (14, 12,   'BUTTON',  'PermissionUpdate',  NULL,                  NULL,                   'system:permission:update',    '编辑权限节点', NULL,              20, TRUE),
    (15, 12,   'BUTTON',  'PermissionDelete',  NULL,                  NULL,                   'system:permission:delete',    '删除权限节点', NULL,              30, TRUE)
ON DUPLICATE KEY UPDATE id = id;

INSERT INTO sys_admin_guard (id) VALUES (1)
ON DUPLICATE KEY UPDATE id = id;

-- ---------------------------------------------------------------------------
-- sys_audit_log
-- ---------------------------------------------------------------------------
-- Who did what, kept as rows and not only as log lines: the application log rotates after 30
-- days and the application process can rewrite it, so it cannot serve as evidence. There is no
-- foreign key to sys_user — a record has to outlive the account it names.
CREATE TABLE IF NOT EXISTS sys_audit_log (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    action      VARCHAR(64)  NOT NULL,
    outcome     VARCHAR(16)  COLLATE utf8mb4_0900_as_cs NOT NULL COMMENT 'SUCCESS or DENIED',
    actor_id    VARCHAR(64),
    target_type VARCHAR(32),
    target_id   VARCHAR(128),
    detail      TEXT,
    request_id  VARCHAR(128),
    occurred_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    -- The retention sweep reads by time; "what happened to this account" reads by actor.
    KEY idx_sys_audit_log_occurred_at (occurred_at),
    KEY idx_sys_audit_log_actor (actor_id, occurred_at DESC),
    CONSTRAINT ck_sys_audit_log_outcome CHECK (outcome IN ('SUCCESS', 'DENIED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ---------------------------------------------------------------------------
-- No administrator is seeded here, on purpose
-- ---------------------------------------------------------------------------
-- A committed account is a committed credential: anyone with the repository (or a fork, or an
-- old tarball) can log in to every instance started from it. The first administrator is created
-- from the environment by BootstrapAdminRunner, and only while the account table is empty:
--
--   RBAC_BOOTSTRAP_ADMIN_USERNAME=admin RBAC_BOOTSTRAP_ADMIN_PASSWORD='...' ...
--
-- See README.md. Accounts after the first one are created through POST /api/users, and passwords
-- can only be reset by an administrator.

-- ---------------------------------------------------------------------------
-- Application account (idempotent; run this file as the schema owner)
-- ---------------------------------------------------------------------------
-- The application connects with this DML-only account, not the schema owner.
-- The development password below matches the defaults in application-dev/test.yml; it is a
-- loopback-only account, but any shared or production database must inject its own secret.
--
-- Two loopback hosts, because MySQL matches the account host literally: a TCP connection from
-- 127.0.0.1 matches '127.0.0.1' when skip_name_resolve is on and 'localhost' when it is off.
-- '%' would expose the account to the network and is never needed by this project.
CREATE USER IF NOT EXISTS 'rbac_app'@'localhost' IDENTIFIED BY 'apppass';
CREATE USER IF NOT EXISTS 'rbac_app'@'127.0.0.1' IDENTIFIED BY 'apppass';

-- Grant per table instead of ON rbac.*. A database-wide grant cannot be narrowed
-- for one table (partial revokes only go from global to database level, not database to table),
-- and the audit table must stay append-only. A table added later therefore needs this file
-- re-run, which is the documented workflow anyway.
REVOKE IF EXISTS SELECT, INSERT, UPDATE, DELETE ON rbac.* FROM 'rbac_app'@'localhost';
REVOKE IF EXISTS SELECT, INSERT, UPDATE, DELETE ON rbac.* FROM 'rbac_app'@'127.0.0.1';

DROP PROCEDURE IF EXISTS grant_app_dml;
DELIMITER $$
CREATE PROCEDURE grant_app_dml(IN app_host VARCHAR(32))
BEGIN
    DECLARE done INT DEFAULT 0;
    DECLARE t VARCHAR(64);
    DECLARE cur CURSOR FOR
        SELECT table_name FROM information_schema.tables
        WHERE table_schema = 'rbac' AND table_name <> 'sys_audit_log';
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = 1;

    OPEN cur;
    read_loop: LOOP
        FETCH cur INTO t;
        IF done THEN
            LEAVE read_loop;
        END IF;
        SET @sql = CONCAT('GRANT SELECT, INSERT, UPDATE, DELETE ON `rbac`.`', t,
                          '` TO ''rbac_app''@''', app_host, '''');
        PREPARE st FROM @sql;
        EXECUTE st;
        DEALLOCATE PREPARE st;
    END LOOP;
    CLOSE cur;
END$$
DELIMITER ;
CALL grant_app_dml('localhost');
CALL grant_app_dml('127.0.0.1');
DROP PROCEDURE grant_app_dml;

-- Audit rows are evidence: the application may write them but must not rewrite or remove them.
-- Retention is an operator job, not an application one: see the commented sweep below.
GRANT SELECT, INSERT ON rbac.sys_audit_log TO 'rbac_app'@'localhost';
GRANT SELECT, INSERT ON rbac.sys_audit_log TO 'rbac_app'@'127.0.0.1';

-- ---------------------------------------------------------------------------
-- Nightly audit retention sweep — operator job, NOT executed by this file
-- ---------------------------------------------------------------------------
-- Run as the schema owner, never as the application account. Replace 365 with the
-- desired retention period in days:
--     mysql -u rbac -p rbac \
--       -e "DELETE FROM sys_audit_log \
--           WHERE occurred_at < DATE_SUB(UTC_TIMESTAMP(6), INTERVAL 365 DAY);"
--
-- The equivalent parameterized form, for reference:
--     SET @retention_days = IFNULL(@retention_days, 365);
--     DELETE FROM sys_audit_log
--     WHERE occurred_at < DATE_SUB(UTC_TIMESTAMP(6), INTERVAL @retention_days DAY);
