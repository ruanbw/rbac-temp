# rbac-server

Java 21 + Spring Boot 4.1.2 的 **RBAC 基座服务**：用户、角色、权限、登录、审计。
只保留 RBAC 相关模块，业务模块（内容、客户端、上传、AI）已全部移除；同级的 `../admin`
是官方 Vben Admin v5.7.0 源码快照，作为管理端前端基座。

技术栈：MySQL 8.0.16+ + Redis + MyBatis-Plus + Sa-Token + MapStruct。

## 目录结构

```
rbac-temp/
├── admin/    Vben Admin v5.7.0（官方源码快照，未改动上游代码）
└── server/   RBAC 基座服务（本目录）
```

两个目录同属一个仓库，可以独立开发、独立部署；仓库根目录的 `README.md` 是总入口。

## 启动

### 1. 启动 MySQL 和 Redis

本地只把 MySQL 和 Redis 放进 Docker，Spring Boot 服务直接在宿主机运行。
下面两条命令使用当前 shell 里的 `MYSQL_ROOT_PASSWORD` / `REDIS_PASSWORD`，不要把真实口令写进命令历史：

```bash
docker run -d --name rbac-mysql \
  -p 127.0.0.1:3306:3306 \
  -e MYSQL_ROOT_PASSWORD="$MYSQL_ROOT_PASSWORD" \
  -e MYSQL_DATABASE=rbac \
  -e TZ=Asia/Shanghai \
  -v "$PWD/sql/init.sql:/docker-entrypoint-initdb.d/00-init.sql:ro" \
  -v rbac-mysql-data:/var/lib/mysql \
  mysql:8.0 \
  --character-set-server=utf8mb4 \
  --collation-server=utf8mb4_0900_ai_ci \
  --default-time-zone=+00:00

docker run -d --name rbac-redis \
  -p 127.0.0.1:6380:6379 \
  redis:8-alpine \
  redis-server --requirepass "$REDIS_PASSWORD" --appendonly yes
```

MySQL 第一次启动时会执行 `sql/init.sql`：建表、写入种子数据，并创建只有 DML 权限的
应用账号。脚本可重复执行。Redis 映射到宿主机 **6380**，因为 6379 常被其他项目占用；
如果本机 6379 空闲，也可以改回 6379，并同步修改下面的 profile 配置。

### 2. 配置

`application.yml` 只放共享的、非密钥配置。连接地址和口令放在 **profile 文件**里：

- `application-local.yml`：本地开发，已被 `.gitignore` 忽略
- `application-dev.yml` / `application-test.yml` / `application-prod.yml`：其他环境，同样不入库
- 这些 profile 文件允许直接写明文密钥；仓库只提交 `application.yml` 和
  `application-local.yml.example`

从示例复制，并按注释补上 `spring.datasource.password`、`spring.data.redis.password` 和
`rbac.bootstrap.admin.password`（示例故意不写这些值，因为它会入库）：

```bash
cp src/main/resources/application-local.yml.example \
  src/main/resources/application-local.yml
```

第一个管理员在 `sys_user` 为空时由 `BootstrapAdminRunner` 用
`rbac.bootstrap.admin`（当前 profile）创建。账号已存在后忽略这两个值。
创建后请尽快修改口令，不要把它留在可被他人读取的配置里。

数据库有两个账号：`rbac`（只用于执行初始化脚本，拥有 DDL 权限）和
`rbac_app`（应用真正连的账号，只有业务表 DML 权限，由 `sql/init.sql` 创建）。
部署到共享环境前请改掉脚本和应用配置里的默认口令。

### 3. 运行

```bash
mvn spring-boot:run
```

默认 profile 是 `local`，可用 `SPRING_PROFILES_ACTIVE` 覆盖。

**审计表是证据，不是日志。** `rbac_app` 对 `sys_audit_log` 只有 `SELECT` / `INSERT`：写进去的记录，
应用自己（以及任何借应用执行的 SQL 注入）改不了也删不了。代价是保留期清理不能交给应用，
由运维夜间执行一次：

```bash
mysql -u rbac -p rbac \
  -e "DELETE FROM sys_audit_log \
      WHERE occurred_at < DATE_SUB(UTC_TIMESTAMP(6), INTERVAL 365 DAY);"
```

**所有 SQL 只有一个文件：`sql/init.sql`。** 建表、种子、应用账号都在里面；清理脚本只在注释里留了示例，
不会在初始化时执行。没有迁移链——这是基座项目，没有需要保留的部署历史。
改表就改这个文件，再重建数据库（数据会丢）。

接口文档（Swagger UI）：<http://localhost:8080/swagger-ui.html>，OpenAPI JSON 在 `/v3/api-docs`，
默认打开。**生产环境必须在 `application-prod.yml` 里设 `springdoc.api-docs.enabled: false` 与
`springdoc.swagger-ui.enabled: false`**，否则接口清单和权限码对匿名访问者可见。
健康检查在 `/actuator/health`。

## 管理端

`../admin` 是 Vben Admin v5.7.0 官方 monorepo 的源码快照（`apps/` 下有 `web-antd`、
`web-ele`、`web-naive`、`web-tdesign`、`web-antdv-next` 等示例应用），上游代码未改动，
git 已重新初始化（单次初始提交），上游仓库为 <https://github.com/vbenjs/vue-vben-admin>：

```bash
cd ../admin
pnpm install
pnpm dev:antd        # http://localhost:5666
```

`apps/web-antd/vite.config.ts` 默认把 `/api` 代理到 `http://localhost:5320/api`（Nitro mock，
由 `apps/web-antd/.env.development` 的 `VITE_NITRO_MOCK=true` 打开）。接真实后端时把
`VITE_NITRO_MOCK` 改为 `false`，并把代理 `target` 改成 `http://localhost:8080`；
开发期不需要给后端加 CORS 配置。

RBAC 页面（登录、用户、角色、权限）在 `apps/web-antd` 中实现：`accessMode` 设为
`backend`，登录后从 `GET /api/auth/routes` 取菜单树动态注册路由，按钮级权限用
`v-access:code="'system:user:create'"` 判断。其他示例应用（`web-ele`、`web-naive` 等）
保持官方原样，可作为派生项目的起点。

## 测试

```bash
mvn test
```

## 权限模型

`sys_permission` 是一棵 vben 风格的路由/权限树，三种节点：

| type | 用途 | 必填字段 |
| --- | --- | --- |
| `CATALOG` | 一级目录，渲染为菜单分组 | `name`、`path`、`code` |
| `MENU` | 页面，对应 `apps/web-antd/src/views` 下的组件 | `name`、`path`、`component`、`code` |
| `BUTTON` | 按钮级权限，前端用 `v-access:code` 判断 | `name`、`code` |

`component` 写成相对 `views/` 的路径（如 `/system/user/index`），vben 的
`normalizeViewPath` 会补成 `../views/system/user/index.vue`。角色通过
`sys_role_permission` 勾选这棵树上的任意节点；用户的有效权限码是其所有启用角色
权限码的并集，`ADMIN` 角色在鉴权时等价于通配符 `*`，但 `GET /api/auth/codes`
对管理员返回的是**全部具体权限码**，因为前端按钮判断需要具体值。

内置节点（`built_in = 1`）由 SQL 种子拥有：不能删除，也不能改结构字段
（父节点、`type`、`name`、`path`、`component`、`code`），但运营可以调整标题、图标、排序、
可见性、状态和重定向——菜单改名不应该要求改 SQL。非内置节点可以自由增删改，只要满足上表的
层级约束；`name`、`code`、`path` 三者全局唯一（vben 用 `name` 做路由名、`path` 做 URL，
重复会让菜单点进错误的页面）；删除一个仍有子节点的节点会被拒绝（409），因为子节点的授权不应该被静默丢掉。

内置的 15 个权限码（`PermissionCodes` 与 `sql/init.sql` 的种子由
`PermissionCodesTest` 强制对齐）：

| 权限码 | 说明 |
| --- | --- |
| `system:read` | 访问系统管理目录 |
| `system:user:read` | 查看用户列表、用户详情 |
| `system:user:create` | 新建用户 |
| `system:user:update` | 编辑用户 |
| `system:user:delete` | 删除用户（含批量） |
| `system:user:reset-password` | 重置用户密码 |
| `system:role:read` | 查看角色列表、角色详情 |
| `system:role:create` | 新建角色 |
| `system:role:update` | 编辑角色 |
| `system:role:delete` | 删除角色 |
| `system:role:assign` | 给角色分配权限（勾选权限树） |
| `system:permission:read` | 查看权限树 |
| `system:permission:create` | 新建目录/菜单/按钮 |
| `system:permission:update` | 编辑目录/菜单/按钮 |
| `system:permission:delete` | 删除目录/菜单/按钮 |

## 接口

所有接口都返回 `Result{code, errorCode, message, data}`；除登录外都需要请求头
`Authorization: Bearer <accessToken>`。

| 方法 | 路径 | 权限码 | 说明 |
| --- | --- | --- | --- |
| POST | `/api/auth/login` | 公开 | 登录，返回 `{accessToken, expiresIn}` |
| POST | `/api/auth/logout` | 登录即可 | 注销当前会话 |
| GET | `/api/auth/me` | 登录即可 | 当前用户信息（含 `homePath`、`roles`） |
| GET | `/api/auth/codes` | 登录即可 | 当前用户的全部权限码 |
| GET | `/api/auth/routes` | 登录即可 | 当前用户的动态路由树 |
| GET | `/api/users` | `system:user:read` | 分页查询用户 |
| GET | `/api/users/options` | `system:user:read` 或新建/编辑用户 | 用户下拉选项 |
| GET | `/api/users/{id}` | `system:user:read` | 用户详情 |
| POST | `/api/users` | `system:user:create` | 新建用户 |
| PUT | `/api/users/{id}` | `system:user:update` | 编辑用户 |
| DELETE | `/api/users/{id}` | `system:user:delete` | 删除用户 |
| POST | `/api/users/batch-delete` | `system:user:delete` | 批量删除用户 |
| POST | `/api/users/{id}/reset-password` | `system:user:reset-password` | 重置密码 |
| GET | `/api/roles` | `system:role:read` | 分页查询角色 |
| GET | `/api/roles/options` | `system:role:read` 或 `system:role:assign` 或用户写权限 | 角色下拉选项（`value` 是 id，`code` 是角色编码） |
| GET | `/api/roles/{id}` | `system:role:read` | 角色详情（含权限码、用户数） |
| POST | `/api/roles` | `system:role:create` | 新建角色 |
| PUT | `/api/roles/{id}` | `system:role:update` | 编辑角色 |
| DELETE | `/api/roles/{id}` | `system:role:delete` | 删除角色 |
| PUT | `/api/roles/{id}/permissions` | `system:role:assign` | 用 `{"codes": [...]}` 覆盖角色的权限码 |
| GET | `/api/permissions` | `system:permission:read` 或 `system:role:assign` | 权限树 |
| GET | `/api/permissions/{id}` | 同上 | 权限节点详情 |
| POST | `/api/permissions` | `system:permission:create` | 新建节点 |
| PUT | `/api/permissions/{id}` | `system:permission:update` | 编辑节点 |
| DELETE | `/api/permissions/{id}` | `system:permission:delete` | 删除节点（有子节点或内置节点拒绝） |

## 约定

- 错误响应统一为 `Result{code, errorCode, message, data}`。**断言用 `errorCode`，不要用 `message`**——后者可能会被改写或翻译。
- 权限码、错误码、审计事件名在 `PermissionCodes` / `BizCode` 中定义。
- Service 不直接调用 `StpUtil` 或 `OffsetDateTime.now()`，改用注入的 `CurrentUser` / `Clock` / `SessionRevoker`。
- 管理端的写操作由 `@Audited` 记录审计（谁、对谁、改了什么），失败请求由错误码表统一记录。

## 没有公开注册

账号由管理员创建，密码也只能由管理员重置。没有自助注册，也没有自助改密——后者属于派生项目的业务范围。

## 与上游的差异

- 删除模块：内容（区县/楼盘/户型/案例/轮播图）、C 端与小程序接口、文件上传与存储、AI 生图、微信登录。
- 权限码、错误码、审计事件名、SQL 种子同步裁剪；`/api/**` 只保留管理员登录态。
- 数据表仅剩 `sys_user`、`sys_role`、`sys_permission`、`sys_user_role`、`sys_role_permission`、
  `sys_admin_guard`、`sys_audit_log`。
- `sys_permission` 由「只读权限码目录」改成 vben 风格的菜单/按钮树，新增权限树 CRUD、
  动态路由（`/api/auth/routes`）、权限码下发（`/api/auth/codes`）三个能力。
- 登录返回 `{accessToken, expiresIn}`，token 走 `Authorization: Bearer`（上游是 `satoken` 头）。
- 包名 `com.rbac`、库名 `rbac`、artifact 名沿用上游，未重命名。
