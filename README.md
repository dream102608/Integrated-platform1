<<<<<<< Updated upstream
# Integrated-platform
一体化平台
=======
# 一体化教学平台

五人实训项目的主框架。当前实现范围是 Vue 前端应用壳、Spring Boot 后端和真实的数据库连通检查；用户管理、组织架构和课程/实践业务尚未实现，界面会明确标记为待开发。

## 技术栈

- 前端：Vue 3、Vite、Element Plus、Axios、Vue Router
- 后端：Java 17、Spring Boot 3、MyBatis-Plus、MySQL 8
- 本地数据库：Docker Compose 启动 MySQL，端口映射为 `3307`

## 启动

需要 Node.js 20+、Java 17+、Maven 3.8+；使用 Compose 管理数据库时还需要 Docker Desktop。也可以连接本机 MySQL，并通过 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD` 修改后端连接配置。

1. 复制 `.env.example` 为 `.env`。其中账号仅供本地开发，请勿用于正式环境。
2. 启动数据库：`docker compose up -d mysql`
3. 启动后端：进入 `backend`，运行 `mvn spring-boot:run`
4. 启动前端：进入 `frontend`，运行 `npm install`，再运行 `npm run dev`
5. 浏览器打开 Vite 输出的本地地址。前端通过 `/api` 代理到 `http://localhost:8080`。

健康检查接口 `GET /api/system/health` 会实际执行 `SELECT 1` 检查数据库连接，并返回后端和数据库状态。数据库未启动时，页面会如实显示数据库不可用。

## 当前状态

- 已实现：主布局、路由入口、前后端 API 联通、数据库健康检查。
- 未实现：登录、账号/组织管理、角色权限、公益实践模块和在线课程模块。后续两套业务模块分别开发、分别启停；教学资源作为独立可选扩展。菜单中的待开发项不会伪装成可用功能。
- 当前没有初始化业务种子数据；公益实践和在线课程模块开发时分别提供可重置的测试数据脚本。

详细接口约定、三人任务边界和模块化需求见 `docs/API_CONTRACT.md`、`docs/TEAM_SPLIT.md` 与 `docs/需求说明书-团队版.md`。
>>>>>>> Stashed changes
