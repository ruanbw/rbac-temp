# rbac-temp

一套可以直接跑起来的 **RBAC 基座**：管理端用 [Vben Admin](https://github.com/vbenjs/vue-vben-admin) v5.7.0，
服务端用 Java 21 + Spring Boot 4.1.2，只保留用户、角色、权限、登录、审计，业务模块全部移除。

```
rbac-temp/
├── admin/    Vben Admin v5.7.0 源码快照（pnpm monorepo，RBAC 控制台在 apps/web-antd）
└── server/   Spring Boot RBAC 基座服务（Maven）
```

两个子项目可以独立开发、独立部署，但放在同一个仓库里一起演进。

## 技术栈

| 端 | 栈 |
| --- | --- |
| admin | Vue 3、Vite、TypeScript、Ant Design Vue、pnpm 10 |
| server | Java 21、Spring Boot 4.1.2、MyBatis-Plus、Sa-Token、MapStruct、MySQL 8、Redis |

## 快速开始

### 1. 服务端

需要 JDK 21、Maven、Docker（MySQL 8 + Redis）。

```bash
cd server
# 先按 server/README.md 启动 MySQL/Redis 并准备 profile 配置
mvn spring-boot:run
```

- 接口：<http://localhost:8080/api>
- Swagger UI：<http://localhost:8080/swagger-ui.html>
- 健康检查：<http://localhost:8080/actuator/health>

建表、种子数据、应用账号都在 `server/sql/init.sql`，首次启动 MySQL 时自动执行。
第一个管理员由 `BootstrapAdminRunner` 创建，账号口令来自 profile 配置。

### 2. 管理端

需要 Node 22.18+ 与 pnpm 10。

```bash
cd admin
pnpm install
pnpm dev:antd     # http://localhost:5666
```

`apps/web-antd` 默认走 Nitro mock（`VITE_NITRO_MOCK=true`）。接真实后端时把它改为 `false`，
并把 `vite.config.ts` 里的代理 `target` 指向 `http://localhost:8080`。

更细的说明见 [server/README.md](server/README.md) 与 [admin/README.md](admin/README.md)。

## 权限模型

`sys_permission` 是一棵 vben 风格的路由/权限树，节点分 `CATALOG`（目录）、`MENU`（页面）、
`BUTTON`（按钮级权限）三类。角色勾选树上的节点，用户的有效权限码是所有启用角色权限码的并集；
`ADMIN` 角色在服务端鉴权时等价于通配符 `*`，但 `/api/auth/codes` 仍返回全部具体权限码，
因为前端按钮判断需要具体值。

内置 15 个权限码（`system:user:*`、`system:role:*`、`system:permission:*`）由 SQL 种子拥有，
不能删除或改结构字段，但可以改标题、图标、排序与可见性。

## 约定

- **密钥不入库。** `application.yml` 只放共享的非密钥配置；连接串与口令放在 profile 文件
  （`application-local.yml` 等），这些文件已被忽略。仓库只提交 `application-local.yml.example`。
- **审计表是证据，不是日志。** 应用账号对 `sys_audit_log` 只有 `SELECT` / `INSERT`，
  保留期清理由运维执行，不给应用删除权限。
- **SQL 只有一个文件。** 没有迁移链，改表就改 `server/sql/init.sql` 并重建数据库。

## License

`admin/` 沿用上游 Vben Admin 的 MIT License（见 [admin/LICENSE](admin/LICENSE)）。
