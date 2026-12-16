# 工程交接

人和 AI 在修改本仓库前先读本文件，再读 `SKILL.md` 与 `docs/需求说明书-团队版.md`。本文件记录当前代码的真实边界，不替代需求说明书和接口契约。

## 维护规则

每次改动代码、接口、数据表或运行方式后，在下方「变更记录」最上方追加一条，不要改写或删除已有记录。记录写清日期、改了什么、为什么、涉及的路径、如何验证、还没做什么。若正文里的目录、模块边界或运行方式已经过时，直接改正文，并在同一条记录中说明改正了哪一段。

## 当前代码

公共平台按 `backend/src/main/java/edu/platform/core/` 与 `frontend/src/core/` 放置。后续公益实践使用 `modules/practice`，在线课程使用 `modules/course`。两个业务模块只能依赖公共用户、组织和文件标识，不能互相引用表或服务。教学资源仍是可选扩展，未开工。

已实现的是健康检查和账号生命周期：

- `GET /api/system/health` 执行 `SELECT 1`。数据库不可用时返回 503，`database` 为 `DOWN`。
- 登录、本人信息、改密、切换授权、退出，以及平台超级管理员对其他账号的分页、启停和重置。
- 身份使用 HttpOnly Session，不使用 JWT。密码只存 BCrypt。改密、重置、启停会递增 `auth_version`，旧会话下次访问失效。
- 仅 `ACTIVE` 且拥有有效授权的账号可登录。平台管理员授权只在平台根组织有效。首次登录或重置后，只能查询本人、改密和退出。不能启停或重置自己。
- 前端隐藏菜单不是权限控制。账号管理接口由后端拒绝非平台管理员。
- 统一响应为 `code/message/data`。未知接口返回明确业务错误，不返回服务器内部细节。

表结构在 `backend/src/main/resources/db/core/V001__identity.sql`，接口细节在 `docs/API_CONTRACT.md`。`dev-seed.sql` 只含虚构演示账号，不随应用启动执行，初始密码是 `ChangeMe1`。

尚未实现：组织维护、用户新增和 Excel 导入、文件服务、角色工作台、操作日志查询页面、公益实践、在线课程。这些页面和接口不要用固定数据表示已完成。

本地默认 Java 可能是 8，后端必须使用 JDK 17。后端测试会连接 `TEST_DB_HOST`、`TEST_DB_PORT`、`TEST_DB_USER`、`TEST_DB_PASSWORD`；未设置时为 `127.0.0.1:33769` 的 `root` 空密码，并且只创建和删除 `teaching_auth_test`。

## 变更记录

### 2026-12-16 建立交接文件并记录公共平台第一轮

建立本文件，供下一位开发者和后续 AI 先了解已实现边界。`README.md` 已指向本文件。同轮代码完成公共平台 A0、A1：健康检查、登录、首次改密、授权切换、退出、平台管理员账号分页与启停重置。后端位于 `backend/src/main/java/edu/platform/core/`，前端位于 `frontend/src/core/`，契约位于 `docs/API_CONTRACT.md`。验证命令是 `mvn -f backend/pom.xml test`（9 项通过）和 `npm run build`。组织维护、用户导入、文件、公益实践和在线课程尚未开始。
