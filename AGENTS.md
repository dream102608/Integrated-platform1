# 工程交接

人和 AI 在修改本仓库前先读本文件，再读 `SKILL.md` 与 `docs/需求说明书-团队版.md`。本文件记录当前代码的真实边界，不替代需求说明书和接口契约。

## 维护规则

每次改动代码、接口、数据表或运行方式后，在下方「变更记录」最上方追加一条，不要改写或删除已有记录。记录写清日期、改了什么、为什么、涉及的路径、如何验证、还没做什么。若正文里的目录、模块边界或运行方式已经过时，直接改正文，并在同一条记录中说明改正了哪一段。

## 当前代码

公共平台按 `backend/src/main/java/edu/platform/core/` 与 `frontend/src/core/` 放置。公益实践使用 `modules/practice`，在线课程使用 `modules/course`。两个业务模块通过公共层复用身份、组织范围和审计，不能互相引用表或服务。教学资源仍是可选扩展，未开工。

公共平台已实现 A0–A7，两个方向已接入工作台：

- `GET /api/system/health` 执行 `SELECT 1`。数据库不可用时返回 503，`database` 为 `DOWN`。
- 登录支持用户名/手机号+密码，以及手机号+验证码（实训固定测试码 `123456`，仅对已登记手机号有效，不自动注册）；本人信息、改密、切换授权、退出，以及平台超级管理员对其他账号的分页、启停和重置。
- 身份使用 HttpOnly Session，不使用 JWT。密码只存 BCrypt。改密、重置、启停会递增 `auth_version`，旧会话下次访问失效。
- 仅 `ACTIVE` 且拥有有效授权的账号可登录。平台管理员授权只在平台根组织有效。使用管理员初始密码或重置密码时，只能查询本人、改密和退出。不能启停或重置自己。
- 学生邀请注册：管理员在「人员管理」按班级和校内学号发码，学生在 `/register` 填写姓名和密码。姓名不能为空、最长 50 个字符，并作为登录账号。注册后必须重新登录，不再强制改密。邀请码有效 24 小时、只用一次、只存摘要。前端首次加载用 `/api/auth/session` 探测，已登录时用 `/api/auth/me` 重查，身份变化通知同源其他标签重新加载。
- 前端隐藏菜单不是权限控制。启停和密码重置仅平台管理员可做。组织维护、人员名录、用户新增及学生导入按当前授权限域；资料附件限本人和范围内管理员。
- 公益实践：班级项目草稿、提交与审批、报名、签到与教师补录、文字成果、驳回重交、审核发放和归档。在线课程：章节课时、固定试卷、审批与本校开放、选课、播放计时与断点、考试、人工评分、发布和撤回重考。两方向均有时长明细导出与打印证明。
- 工作台：各业务模块通过 `ModuleEntry.summarize` 提供当前授权的待办数及学生有效时长、证明数。公共层不直接查询业务表。关闭的方向不显示，不返回汇总。Vite 开发缓存与 `build` 产物分离。
- 统一响应为 `code/message/data`。未知接口返回明确业务错误，不返回服务器内部细节。

表结构在 `backend/src/main/resources/db/`。公共库执行 V001、V002、V006，公益实践执行 V003，在线课程按顺序执行 V004、V005。升级步骤与独立开关见 `README.md`，接口见 `docs/API_CONTRACT.md` 和 `docs/BUSINESS_API.md`。`dev-seed.sql` 只含虚构演示账号，不随应用启动执行，初始密码是 `ChangeMe1`。

尚未实现：完整日志检索、实践跨校多范围、成果附件、第三方实践导入、公共题库与题目导入、课程资料上传、站内消息。视频使用可直接播放的外部 URL；证明使用浏览器打印/另存 PDF，未做服务端签章或验真。不要用固定数据表示已完成。

本地默认 Java 可能是 8，后端必须使用 JDK 17。后端测试会连接 `TEST_DB_HOST`、`TEST_DB_PORT`、`TEST_DB_USER`、`TEST_DB_PASSWORD`；未设置时为 `127.0.0.1:33769` 的 `root` 空密码，并且只创建和删除 `teaching_auth_test`。

## 变更记录

### 2026-12-17 门面 UI 升级与 Nanobanana 定制插画（活力校园实践社）

按用户选定的「活力校园实践社」方向重点改造门面页面：使用 Nanobanana 生成 3 张同色系校园/实践/课程主题插画（`frontend/src/core/assets/campus-hero.jpg`、`practice-banner.jpg`、`course-banner.jpg`），并裁剪融合到纯白卡片槽位；升级 `frontend/src/core/style.css` 为鼠尾草绿（`#1d6f5d`）+ 暖珊瑚橙（`#ea6b35`）主题变量，支持 `prefers-reduced-motion`；改造 `frontend/src/core/pages/LoginPage.vue`（左栏校园主视觉与轻量品牌卡片、窄屏顶部聚焦建筑树冠不裁切人物、分段式密码/验证码登录切换与高对比主按钮）、`frontend/src/core/App.vue`（胶囊主导航、右侧服务状态入口与去重身份芯片）、`frontend/src/core/components/PlatformBrand.vue`、`frontend/src/core/pages/DashboardPage.vue`（行动引导横幅、学生精简学籍条+三项核心指标、管理员账号启用率真实比例条、双栏图文隔离的模块画报卡与 375px 适配）、`frontend/src/core/components/AwardProof.vue`（屏幕内荣誉证明卡与打印双线印章证书样式）及 `frontend/index.html` 主题色。功能逻辑、接口与其余列表页布局结构未改动。验证：最终改稿后在 `frontend` 执行 `npm run build` 通过（3.18s）；连接临时 `127.0.0.1:33769` 测试库拉起前后端并在内置浏览器完成桌面端 `1280x800` 与移动端 `375x812` 实机截图（两轮独立设计评审从 5.5/10 提升至 6.2/10 后再做一轮针对性修正并复截 5 张终稿图，均无控制台及网络报错）。尚未在浏览器中实测已发放证明的 `AwardProof` 证书卡片（当前测试库学生暂无已发证记录），也未针对 `OrgsPage`、`DirectoryPage`、`UsersPage` 与 `ModuleBoard` 做全站布局改版。

### 2026-12-17 同步新代码压缩包并保留乱码修复

将 `Integrated-platform1-main.zip` 的新增改动合入当前仓库，同时保留此前已提交的启动纠偏与 `utf8mb4` 字符集修复：保留 `core/system/StoredTextRepair`、`StoredTextRepairTest`、各 SQL 脚本与 `application.yml` 中的 `SET NAMES utf8mb4` / `utf8mb4_0900_ai_ci`；合入手机号验证码登录（`AuthController`、`AuthInterceptor`、`AuthService`、`AuthFlowTest`、`docs/API_CONTRACT.md`、`frontend/src/core/api.js`、`LoginPage.vue`、`README.md`、`AGENTS.md` 正文登录说明）与新增文档 `一体化教学平台_需求分析+ER图+接口命名.docx`；按确认将 `application.yml` 默认数据源更新为 `127.0.0.1:3306/teaching`（`root`/`123456`，保留 `DB_*` 环境变量覆盖与 `SET NAMES utf8mb4`），并同步更新其余文件换行符及本地构建/IDE 缓存目录。验证：JDK 17 下在 `frontend` 执行 `npm run build` 通过；连接本机临时 `127.0.0.1:33769` MySQL 8 测试实例执行 `mvn -o -B -ntp -f backend/pom.xml test`，44 项测试全部通过（含验证码登录 2 项与 `StoredTextRepairTest` 1 项）。未在浏览器做端到端交互回归，未连接 3306 业务库运行应用。

### 2026-12-17 本机数据源切换与数据库修复

本机没有原开发机的 `D:\DevEnv` 工具链，`start.bat` 不可用；本机 MySQL 8.4 服务运行在 3306（root 密码 123456）。将 `application.yml` 数据源默认值从 `127.0.0.1:3307/teaching`（teaching/空密码）改为 `127.0.0.1:3306/teaching`（root/123456），仍保留 `DB_URL`/`DB_USERNAME`/`DB_PASSWORD` 环境变量覆盖，不写死明文（默认值仅本机演示）。原因：此前手工改过的配置用不存在的 `teaching` 用户连 3306，Access denied，健康检查 `database DOWN`。已在本机 3306 创建 `teaching` 库并执行 V001–V006 与演示数据。验证：临时以 8088 启动后端，`GET /api/system/health` 返回 `database UP`，随后停掉验证实例。注意：集成测试仍默认连接 33769 隔离实例（root 空密码），该实例不随系统启动，如未运行需先启动或设置 `TEST_DB_*`。

### 2026-12-17 手机号验证码登录入口（FR-01 收尾）

按需求说明书 FR-01 补齐验证码入口：登录页增加「密码登录/验证码登录」切换，`POST /api/auth/sms-code` 仅对已登记手机号生效（未登记返回 400，任何路径不创建账号），`POST /api/auth/sms-login` 用实训固定测试码 `123456`（后端控制台模拟发送，需求 2.2 允许）登录，与密码登录共用停用、无授权拒绝和首次改密规则，不绕过强制改密。用户名/手机号+密码登录、首次强制改密、用户改密、管理员重置、启停不删业务数据此前已实现，本轮未改动，仅验证一致性。涉及 `AuthService`、`AuthController`、`AuthInterceptor`、`AuthFlowTest`、`LoginPage.vue`、`api.js`、`docs/API_CONTRACT.md` A7、`README.md` 及正文登录描述。验证：本机无 JDK 17，用 JDK 25（编译 target 17）`mvn -B -ntp -f backend/pom.xml package` 连接独立 MySQL 8.4 共 43 项通过，新增 2 项（未登记手机号被拒且账号数不变、验证码/停用/无授权/首次改密规则）；`npm run build` 通过。未加发送频率限制、图形验证码或真实短信网关；未在浏览器做端到端验证。

### 2026-12-16 启动时纠正导入乱码

网站上姓名和组织名乱码，是 UTF-8 的 SQL 被 Latin-1 客户端写入数据库，不是页面源码写错。`application.yml` 的连接初始化执行 `SET NAMES utf8mb4`；V001–V006、演示数据和两套业务脚本开头也固定该字符集。`core/system/StoredTextRepair` 只修正十六进制里含 `C3` 的乱码记录，正常中文保持不变。重启已部署的后端后自动生效，用户不用执行 SQL。

### 2026-12-16 注册改为填写姓名

学生注册不再自选用户名，改为填写姓名。姓名去空白后不能为空、最长 50 个字符，不能是 11 位纯数字，并同时写入 `sys_user.username` 与 `real_name`，随后用姓名或手机号登录。接口改为 `{inviteCode,studentNo,realName,password}`，成功返回 `{realName}`。登录页去掉「系统状态」入口，登录框提示改为姓名、用户名或手机号。涉及 `LoginPage.vue`、`api.js`、`DirectoryRules`、`DirectoryService`、`RegistrationService`、`RegistrationTest`、`docs/API_CONTRACT.md` 和 `README.md`。

### 2026-12-16 A7 登录鉴权和学生邀请注册

为避免匿名注册自选高权限、登录态与页面授权不一致，后端 `core/auth` 统一不可变会话身份、访客探测和受保护接口检查，`core/directory` 共用开户逻辑并增加一次性邀请、核销及审计。`frontend/src/core` 更新登录注册页面、人员管理发码、路由及跨标签身份同步。`db/core/V006__registration.sql` 新建邀请表；`start.bat`、`docker-compose.yml`、测试初始化和 `README.md` 同步升级。更新正文的功能边界、初始密码规则和表版本，契约见 `docs/API_CONTRACT.md` A7。

独立 MySQL 8（33779）验证 V005 演示库升级保留 5 个账号；JDK 17 `mvn -o -B -ntp -f backend/pom.xml package` 41 项通过，含并发核销、失效、重复、越权；`frontend` 的 `npm run build` 和 `git diff --check` 通过。Edge 验证管理员发码、375px 注册、用户名与手机号登录、名录一致、强制改密、切换授权及双标签退出。未升级运行中的 `teaching` 库，未执行 Compose 和一键启动完整冷启动；不含短信验证码或开放式教师/管理员注册。

### 2026-12-16 统一公共管理、角色待办和双模块自检

公共平台 A2–A5 涉及后端 `core/org`、`core/directory`、`core/file`、`core/dashboard` 和前端 `frontend/src/core`：组织维护、人员及按行导入、附件、按授权查询，保留原平台级账号安全边界。衔接当前分支已有实践和课程主线，补充 A6，修正上方「当前代码」的工作台范围：`core/modules`、两方向 Mapper/Service 和 `DashboardPage.vue` 分别统计待办、有效时长和证明，撤回与重考不重复计入。契约见 `docs/API_CONTRACT.md`。`frontend/vite.config.js`、`.gitignore` 修复构建清空开发缓存引起的 504；`start.bat`、`README.md` 修正依赖安装成功仍退出、迁移失败继续启动和就绪检查未经过前端的问题。

自检：JDK 17，独立 MySQL 8 端口 33779，`mvn -o -B -ntp -f backend/pom.xml package` 35 项通过，含单独关闭及同时关闭两方向、驳回重交、成绩撤回重考和工作台变化。运行 Vite 时执行 `npm run build` 后，Edge 三个独立身份验证建项、审批、报名签到、提交审核、刷新后 1 小时 / 1 份证明、课程入口、375px 宽工作台、Excel 成功 1 行 / 重复失败 1 行。启动脚本验证了端口占用提前退出，未中断已有服务做完整冷启动。未新增迁移，未在浏览器重跑整套课程考试；其余未实现项见正文。

### 2026-12-16 增加 Windows 一键启动

新增根目录 `start.bat`，并在 `README.md` 启动节说明。脚本固定 JDK 17，连接本机 33769 的 `teaching` 库，缺表时按顺序执行 V001–V005 和空库演示数据；后端使用 8088，前端使用 5173。原因是本机默认 Java 8，且 8080 已被其他程序占用。验证方式是双击或在命令行运行脚本，确认健康检查和登录页。尚未提供对应的一键停止脚本。

### 2026-12-16 接入公益实践与在线课程主流程

为验证学生从参与到取得时长与证明的实际流程，新增后端 `modules/practice`、`modules/course`，对应前端 `frontend/src/modules/`、各自 SQL、测试和 `docs/BUSINESS_API.md`。公共 `core/modules`、前端公共组件和工作台复用授权、审计、表单及打印；更新 Compose 初始化、README 升级步骤和上文已过时的功能边界。修正视频自然播完少计一秒的问题和 Windows 下测试库角色名编码。JDK 17 `mvn -o -B -ntp -f backend/pom.xml package` 连接独立 MySQL 8，34 项通过，含分别关闭两模块、驳回重交、重复发放和撤回重考；`frontend` 的 `npm run build` 通过。Edge 使用三个独立测试会话走通教师建项/建课、校管审批开放、学生参加和真实播放五秒测试视频、交卷出分、档案、CSV 下载及撤回；校验证明打印内容，未实际保存 PDF。未完成项见正文，未升级正式数据库。

### 2026-12-16 建立交接文件并记录公共平台第一轮

建立本文件，供下一位开发者和后续 AI 先了解已实现边界。`README.md` 已指向本文件。同轮代码完成公共平台 A0、A1：健康检查、登录、首次改密、授权切换、退出、平台管理员账号分页与启停重置。后端位于 `backend/src/main/java/edu/platform/core/`，前端位于 `frontend/src/core/`，契约位于 `docs/API_CONTRACT.md`。验证命令是 `mvn -f backend/pom.xml test`（9 项通过）和 `npm run build`。组织维护、用户导入、文件、公益实践和在线课程尚未开始。
