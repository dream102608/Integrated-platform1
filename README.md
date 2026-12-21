# 一体化教学平台

公共平台支持账号和授权、组织、人员与学生导入、资料附件、工作台。工作台提供公益实践、在线课程和可选教学资源的独立入口。详细范围见 `docs/BUSINESS_API.md`。继续开发前先看 `AGENTS.md`，每次修改后都在该文件的变更记录顶部追加一条。

## 技术栈

- 前端：Vue 3、Vite、Element Plus、Axios、Vue Router
- 后端：Java 17、Spring Boot 3、MyBatis-Plus、MySQL 8
- 登录状态：HttpOnly Session Cookie。浏览器不保存密码。

本机默认 `java` 如果是 Java 8，启动后端前要先把 `JAVA_HOME` 指到 JDK 17。

## 启动

Windows 本机演示可双击 `start.bat`。脚本依赖本机 `D:\DevEnv` 工具链、已有的本地 MySQL 数据目录或运行中的 `127.0.0.1:33769` 实例（仅限隔离演示环境，root 空密码）。其他电脑请使用下方手动启动步骤。不要把临时目录作为正式数据存储。

脚本先检查 `8088` 和 `5173` 是否空闲，再检查 `teaching` 库并按顺序补齐迁移；演示种子只向空库写入。迁移失败时停止，请先备份并检查表结构。前端代理健康检查成功后打开 `http://127.0.0.1:5173/login`。升级时先关闭原来的前后端窗口，再运行脚本，避免新页面调用旧后端。

### 手动启动

1. 准备 MySQL 8，并创建数据库 `teaching`。可在根目录按 `.env.example` 设置 `.env` 中的数据库密码后执行 `docker compose up -d mysql`，空数据目录首次启动按初始化目录中的迁移执行。已有数据库不会自动升级，按下节补齐缺失脚本。
2. 需要演示账号时，再手工执行一次 `backend/src/main/resources/db/core/dev-seed.sql`。五个账号都是虚构数据，初始密码为 `ChangeMe1`，首次登录必须修改。不要在正式环境使用这组数据。
3. 按 `.env.example` 设置 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD`。后端直接读取这些环境变量，不会自动加载 `.env`。
4. 在 `backend` 执行 `mvn spring-boot:run`。
5. 在 `frontend` 执行 `npm install` 和 `npm run dev`。页面通过 `/api` 访问 `http://localhost:8080`。

`GET /api/system/health` 每次执行 `SELECT 1`。数据库停止后，页面显示数据库不可用，而不是固定的正常状态。

数据库连接在每次取出时执行 `SET NAMES utf8mb4`。后端启动时会自动把「UTF-8 被当成 Latin-1 导入」的姓名、角色名、组织名和课程/项目标题纠正回来，不改动已经正常的中文。重新部署并重启后端即可，用户不需要执行 SQL。建表和演示脚本开头也有 `SET NAMES utf8mb4`。

### 已有数据库升级

先备份数据库。使用 UTF-8 在 `teaching` 库中按以下顺序执行尚未执行的脚本，每个只执行一次。不要清空数据卷或重放已执行的建表语句。

1. `backend/src/main/resources/db/core/V001__identity.sql`：身份、组织与审计。
2. `backend/src/main/resources/db/core/V002__management.sql`：学籍与附件。
3. `backend/src/main/resources/db/modules/practice/V003__practice.sql`：公益实践。
4. `backend/src/main/resources/db/modules/course/V004__course.sql`：在线课程。
5. `backend/src/main/resources/db/modules/course/V005__withdrawal.sql`：成绩撤回与有效时长唯一约束，在线课程必须执行。
6. `backend/src/main/resources/db/core/V006__registration.sql`：学生邀请注册，已有 V005 的库只需新增这张表，不必重导演示账号。
7. `backend/src/main/resources/db/modules/course/V007__lesson_material.sql`：为课时增加可选资料链接。
8. `backend/src/main/resources/db/modules/practice/V008__project_scope.sql`：为实践项目增加开放组织范围。
9. `backend/src/main/resources/db/modules/practice/V009__participant_org.sql`：记录学生报名时组织，用于跨班参与时的数据授权。
10. `backend/src/main/resources/db/core/V010__audit_scope.sql`：为操作日志记录查询范围。
11. `backend/src/main/resources/db/core/V011__notifications.sql`：用户站内消息及已读状态。
12. `backend/src/main/resources/db/modules/practice/V011__external_hours.sql`：第三方实践时长导入批次、逐行结果及有效学时。
13. `backend/src/main/resources/db/modules/course/V012__question_bank.sql`：公共、组织和课程题库；Excel 导入及组卷在课程编辑页操作。
14. `backend/src/main/resources/db/modules/resource/V013__teaching_resources.sql`：教学资源审核、附件、评价、收藏、使用记录及课程关联。仅启用资源模块时执行。
15. `backend/src/main/resources/db/core/V014__archive_stats.sql`：学生档案补充专业、年级、入学年份字段；公益实践项目增加线上/线下类型（`mode`）。
16. `backend/src/main/resources/db/core/V015__practice_enhance.sql`：公益实践项目负责人/完成要求/允许材料类型/证书开关/签到码/多参与单位、项目时间线、过程记录与正式成果、线下时长审核及导入批次撤回字段。
17. `backend/src/main/resources/db/modules/course/V016__course_center.sql`：课程封面/分类/授课教师/机构/负责人/规则/推荐/版本字段，多学校开放表 `course_school`，题库解析/难度/标签/知识点字段，成绩保存字段、主观题逐题评分与成绩修改记录表。

公益实践、在线课程和教学资源默认启用。按需停用时，在后端设置 `MODULES_PRACTICE_ENABLED=false`、`MODULES_COURSE_ENABLED=false` 或 `MODULES_RESOURCE_ENABLED=false`，并在 `frontend/.env.local` 设置对应的 `VITE_MODULE_PRACTICE_ENABLED=false`、`VITE_MODULE_COURSE_ENABLED=false` 或 `VITE_MODULE_RESOURCE_ENABLED=false`，重启后端、重新启动或构建前端。停用不删表；资源模块停用时不装配资源 API、工作台入口或课程关联接口。

### 学生注册与登录

1. 平台、学校或学院管理员登录并完成首次改密，在「人员管理 → 邀请注册」选择管辖班级，核对学生姓名、学号及可选手机号，生成邀请码。邀请码只展示一次，请私下交给本人。24 小时内可使用一次，重发即替换原码。
2. 学生在登录页选择「学生注册」或打开 `/register`，填写邀请码、学号、姓名和自设密码。姓名不能为空，最长 50 个字符。管理员与学生若在一台电脑演示，请使用不同浏览器配置文件或先退出管理员账号。
3. 注册后返回登录页，使用姓名或管理员登记的手机号加密码登录。原有演示账号仍使用用户名登录。注册只授予对应班级学生身份；教师和管理员仍由有权限的上级开户。已由管理员新增或导入的学生不重复注册，使用分配的初始密码登录并改密。

登录页还提供「验证码登录」：输入已登记的手机号获取验证码，实训阶段使用固定测试码 `123456`（后端控制台同步输出），仅对已存在手机号生效，不自动注册新账号。验证码登录不绕过首次改密。

同源标签页共享 Session。登录、退出、改密和授权切换后，支持 BroadcastChannel 的浏览器会通知其他标签重新向后端确认身份，不传送账号资料或密码。接口规则与异常情形见 `docs/API_CONTRACT.md` A7。

### 演示两条主流程

工作台根据当前授权展示业务入口和待办数。管理员可查看待审批、待开放和待评阅的事项，教师查看待审成果与待评答卷，学生查看待签到、待提交、待学习或重考的任务以及两类有效时长、证明数。点击对应入口进入业务页面，切回工作台或点击刷新后重新计算。统计口径见 `docs/API_CONTRACT.md` A6。

- 用 `class.teacher` 新建项目，活动时间包含当前时间，保存并提交审批。`school.admin` 审核通过。`student.one` 报名、签到、提交成果。教师审核通过后归档，学生刷新查看时长并打印证明。
- 教师建课，填写可直接播放的 HTTP(S) 视频 URL、实际时长和总分 100 分的试卷，提交审批。校管审核后点击“开放给本校学生”。学生选课、完成必修课时后交卷；教师评阅并发布，学生刷新查看成绩、重考或打印证明。每次换角色请退出重登或使用不同的浏览器配置文件，普通标签页共用会话。

## 验证

在 JDK 17 下，于项目根目录执行：

```text
mvn -f backend/pom.xml test
```

集成测试会连接 `TEST_DB_HOST`、`TEST_DB_PORT`、`TEST_DB_USER`、`TEST_DB_PASSWORD` 指定的 MySQL 8 管理员账号。未设置时使用 `127.0.0.1:33769` 的 `root` 和空密码。测试只创建并删除 `teaching_auth_test`，不要把这组变量指向正式库。覆盖错误密码、停用账号、无效授权、首次改密、旧会话失效、越权访问、重复启停、密码重置和授权切换，并核对密码哈希、账号状态和审计记录。

前端在 `frontend` 运行 `npm run build`。后端还覆盖实践报名、成果审核、课程计时与重考、时长唯一性和单独关闭各模块。接口和表关系见 `docs/API_CONTRACT.md`、`docs/BUSINESS_API.md`。分工和完整需求见 `docs/TEAM_SPLIT.md`、`docs/需求说明书-团队版.md`。

开发缓存保存于 `frontend/.vite-cache/<mode>`，生产构建写入 `frontend/build`。两者不能共用目录，否则打包后开发页面可能出现 `504 Outdated Optimize Dep`。切换到新配置后，如仍在使用旧开发服务，请重启该服务并刷新浏览器。
