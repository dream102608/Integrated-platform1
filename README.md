# 一体化教学平台

当前完成的是公共平台第一轮：系统健康检查，以及用户名或手机号登录、首次改密、授权切换、退出、平台管理员对其他账号的启停和重置。组织维护、用户新增与导入、文件、公益实践和在线课程尚未开始。统计和业务页面不会用假数据代替。继续开发前先看 `AGENTS.md`，每次修改后都在该文件的变更记录顶部追加一条。

## 技术栈

- 前端：Vue 3、Vite、Element Plus、Axios、Vue Router
- 后端：Java 17、Spring Boot 3、MyBatis-Plus、MySQL 8
- 登录状态：HttpOnly Session Cookie。浏览器不保存密码。

本机默认 `java` 如果是 Java 8，启动后端前要先把 `JAVA_HOME` 指到 JDK 17。

## 启动

1. 准备 MySQL 8，并创建数据库 `teaching`。可以使用 Docker Compose：`docker compose up -d mysql`。数据库首次初始化时只会执行 `backend/src/main/resources/db/core/V001__identity.sql`。
2. 需要演示账号时，再手工执行一次 `backend/src/main/resources/db/core/dev-seed.sql`。五个账号都是虚构数据，初始密码为 `ChangeMe1`，首次登录必须修改。不要在正式环境使用这组数据。
3. 按 `.env.example` 设置 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD`。后端直接读取这些环境变量，不会自动加载 `.env`。
4. 在 `backend` 执行 `mvn spring-boot:run`。
5. 在 `frontend` 执行 `npm install` 和 `npm run dev`。页面通过 `/api` 访问 `http://localhost:8080`。

`GET /api/system/health` 每次执行 `SELECT 1`。数据库停止后，页面显示数据库不可用，而不是固定的正常状态。

## 验证

在 JDK 17 下，于项目根目录执行：

```text
mvn -f backend/pom.xml test
```

集成测试会连接 `TEST_DB_HOST`、`TEST_DB_PORT`、`TEST_DB_USER`、`TEST_DB_PASSWORD` 指定的 MySQL 8 管理员账号。未设置时使用 `127.0.0.1:33769` 的 `root` 和空密码。测试只创建并删除 `teaching_auth_test`，不要把这组变量指向正式库。覆盖错误密码、停用账号、无效授权、首次改密、旧会话失效、越权访问、重复启停、密码重置和授权切换，并核对密码哈希、账号状态和审计记录。

接口、表关系和本轮边界见 `docs/API_CONTRACT.md`。分工和完整需求见 `docs/TEAM_SPLIT.md`、`docs/需求说明书-团队版.md`。
