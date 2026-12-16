# 一体化教学平台

公共平台支持账号和授权、组织、人员与学生导入、资料附件、工作台。工作台提供公益实践和在线课程的独立入口。当前交付两条主流程，详细范围见 `docs/BUSINESS_API.md`。继续开发前先看 `AGENTS.md`，每次修改后都在该文件的变更记录顶部追加一条。

## 技术栈

- 前端：Vue 3、Vite、Element Plus、Axios、Vue Router
- 后端：Java 17、Spring Boot 3、MyBatis-Plus、MySQL 8
- 登录状态：HttpOnly Session Cookie。浏览器不保存密码。

本机默认 `java` 如果是 Java 8，启动后端前要先把 `JAVA_HOME` 指到 JDK 17。

## 启动

Windows 可在项目根目录双击 `start.bat`。它使用 JDK 17 和本机 `127.0.0.1:33769` 的 MySQL，自动补齐缺失的 V001–V005，并打开 `http://127.0.0.1:5173/login`。后端监听 `8088`，避免与其他占用 `8080` 的程序冲突。演示账号和初始密码见脚本结束提示。

1. 准备 MySQL 8，并创建数据库 `teaching`。可在根目录按 `.env.example` 设置 `.env` 中的数据库密码后执行 `docker compose up -d mysql`，空数据目录首次启动依次执行 V001–V005。已有数据库不会自动升级，按下节补齐缺失脚本。
2. 需要演示账号时，再手工执行一次 `backend/src/main/resources/db/core/dev-seed.sql`。五个账号都是虚构数据，初始密码为 `ChangeMe1`，首次登录必须修改。不要在正式环境使用这组数据。
3. 按 `.env.example` 设置 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD`。后端直接读取这些环境变量，不会自动加载 `.env`。
4. 在 `backend` 执行 `mvn spring-boot:run`。
5. 在 `frontend` 执行 `npm install` 和 `npm run dev`。页面通过 `/api` 访问 `http://localhost:8080`。

`GET /api/system/health` 每次执行 `SELECT 1`。数据库停止后，页面显示数据库不可用，而不是固定的正常状态。

### 已有数据库升级

先备份数据库。使用 UTF-8 在 `teaching` 库中按以下顺序执行尚未执行的脚本，每个只执行一次。不要清空数据卷或重放已执行的建表语句。

1. `backend/src/main/resources/db/core/V001__identity.sql`：身份、组织与审计。
2. `backend/src/main/resources/db/core/V002__management.sql`：学籍与附件。
3. `backend/src/main/resources/db/modules/practice/V003__practice.sql`：公益实践。
4. `backend/src/main/resources/db/modules/course/V004__course.sql`：在线课程。
5. `backend/src/main/resources/db/modules/course/V005__withdrawal.sql`：成绩撤回与有效时长唯一约束，在线课程必须执行。

两个方向默认启用。停用某一方向时，在后端设置 `MODULES_PRACTICE_ENABLED=false` 或 `MODULES_COURSE_ENABLED=false`，在 `frontend/.env.local` 中设置相应的 `VITE_MODULE_PRACTICE_ENABLED=false` 或 `VITE_MODULE_COURSE_ENABLED=false`，重启后端、重新启动或构建前端。停用不删表。

### 演示两条主流程

- 用 `class.teacher` 新建项目，活动时间包含当前时间，保存并提交审批。`school.admin` 审核通过。`student.one` 报名、签到、提交成果。教师审核通过后归档，学生刷新查看时长并打印证明。
- 教师建课，填写可直接播放的 HTTP(S) 视频 URL、实际时长和总分 100 分的试卷，提交审批。校管审核后点击“开放给本校学生”。学生选课、完成必修课时后交卷；教师评阅并发布，学生刷新查看成绩、重考或打印证明。每次换角色请退出重登或使用不同的浏览器配置文件，普通标签页共用会话。

## 验证

在 JDK 17 下，于项目根目录执行：

```text
mvn -f backend/pom.xml test
```

集成测试会连接 `TEST_DB_HOST`、`TEST_DB_PORT`、`TEST_DB_USER`、`TEST_DB_PASSWORD` 指定的 MySQL 8 管理员账号。未设置时使用 `127.0.0.1:33769` 的 `root` 和空密码。测试只创建并删除 `teaching_auth_test`，不要把这组变量指向正式库。覆盖错误密码、停用账号、无效授权、首次改密、旧会话失效、越权访问、重复启停、密码重置和授权切换，并核对密码哈希、账号状态和审计记录。

前端在 `frontend` 运行 `npm run build`。后端还覆盖实践报名、成果审核、课程计时与重考、时长唯一性和单独关闭各模块。接口和表关系见 `docs/API_CONTRACT.md`、`docs/BUSINESS_API.md`。分工和完整需求见 `docs/TEAM_SPLIT.md`、`docs/需求说明书-团队版.md`。
