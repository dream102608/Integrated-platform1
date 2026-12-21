# 工程交接

人和 AI 在修改本仓库前先读本文件，再读 `SKILL.md` 与 `docs/需求说明书-团队版.md`。本文件记录当前代码的真实边界，不替代需求说明书和接口契约。

## 维护规则

每次改动代码、接口、数据表或运行方式后，在下方「变更记录」最上方追加一条，不要改写或删除已有记录。记录写清日期、改了什么、为什么、涉及的路径、如何验证、还没做什么。若正文里的目录、模块边界或运行方式已经过时，直接改正文，并在同一条记录中说明改正了哪一段。

## 当前代码

公共平台按 `backend/src/main/java/edu/platform/core/` 与 `frontend/src/core/` 放置。公益实践使用 `modules/practice`，在线课程使用 `modules/course`，可选教学资源使用 `modules/resource`。业务模块通过公共层复用身份、组织范围、文件授权和审计；实践、课程、资源不能直接引用另一业务模块的表或服务。资源与课程仅通过可选的 `CourseLinkAccess` 接口关联。

公共平台已实现 A0–A8，两个方向已接入工作台：

- `GET /api/system/health` 执行 `SELECT 1`。数据库不可用时返回 503，`database` 为 `DOWN`。
- 登录支持用户名/手机号+密码，以及手机号+验证码（实训固定测试码 `123456`，仅对已登记手机号有效，不自动注册）；本人信息、改密、切换授权、退出，以及平台超级管理员对其他账号的分页、启停和重置。
- 身份使用 HttpOnly Session，不使用 JWT。密码只存 BCrypt。改密、重置、启停会递增 `auth_version`，旧会话下次访问失效。
- 仅 `ACTIVE` 且拥有有效授权的账号可登录。平台管理员授权只在平台根组织有效。使用管理员初始密码或重置密码时，只能查询本人、改密和退出。不能启停或重置自己。
- 学生邀请注册：管理员在「人员管理」按班级和校内学号发码，学生在 `/register` 填写姓名和密码。姓名不能为空、最长 50 个字符，并作为登录账号。注册后必须重新登录，不再强制改密。邀请码有效 24 小时、只用一次、只存摘要。前端首次加载用 `/api/auth/session` 探测，已登录时用 `/api/auth/me` 重查，身份变化通知同源其他标签重新加载。
- 前端隐藏菜单不是权限控制。启停和密码重置仅平台管理员可做。组织维护、人员名录、用户新增及学生导入按当前授权限域；资料附件限本人和范围内管理员。
- 公益实践：班级项目草稿、按班级/学院/学校/平台范围发布与审批、范围内报名、签到与教师补录、文字成果及 PNG/JPEG/PDF/DOCX/XLSX 附件、驳回重交、审核发放和归档。附件绑定提交版本，按本人或当前授权范围下载；参加时记录班级以隔离跨范围参与者。第三方实践时长导入代码已加入：授权组织管理员上传 XLSX，逐行校验在校学号、时长和完成时间，记录来源编号、批次、失败/重复行及原始文件；成功记录计入学生汇总，尚未构建和联调。在线课程：章节课时与可选 HTTP/HTTPS 资料链接、受控课程附件、固定试卷、审批与本校开放、选课、播放计时与断点、考试、人工评分、发布和撤回重考。管理端含学习、考试、有效时长及证书 CSV 导出代码；题库 API、XLSX 导入及编辑页支持公共、组织和课程范围；尚未构建和联调。教学资源：创建人可维护草稿、附件、提交审核；授权管理员复核，学生按组织范围检索已发布资源，支持 PDF/图片预览、附件下载、收藏、评分、课程关联和访问统计。V013、接口与页面已加入，尚未构建和联调。
- 工作台：各业务模块通过 `ModuleEntry.summarize` 提供当前授权的待办数及学生有效时长、证明数。公共层不直接查询业务表。关闭的方向不显示，不返回汇总。Vite 开发缓存与 `build` 产物分离。
- 统一响应为 `code/message/data`。未知接口返回明确业务错误，不返回服务器内部细节。

表结构在 `backend/src/main/resources/db/`。公共库执行 V001、V002、V006、V010、V011，公益实践执行 V003、V008、V009、V011，在线课程执行 V004、V005、V007、V012，可选教学资源执行 V013。升级步骤与独立开关见 `README.md`，接口见 `docs/API_CONTRACT.md` 和 `docs/BUSINESS_API.md`。`dev-seed.sql` 只含虚构演示账号，不随应用启动执行，初始密码是 `ChangeMe1`。

尚未完成：本批实践导入、课程题库/附件/统计、站内消息和教学资源的静态检查、构建与联调。视频仍使用外部 URL；课程课件既支持外链也支持受控附件。证明使用浏览器打印/另存 PDF，未做服务端签章或验真。不要用固定数据表示已完成。

本地默认 Java 可能是 8，后端必须使用 JDK 17。后端测试会连接 `TEST_DB_HOST`、`TEST_DB_PORT`、`TEST_DB_USER`、`TEST_DB_PASSWORD`；未设置时为 `127.0.0.1:33769` 的 `root` 空密码，并且只创建和删除 `teaching_auth_test`。

## 变更记录

### 2026-12-21 在线课程第三批增强（V016）

按差距清单继续补齐在线课程：新增 `backend/src/main/resources/db/modules/course/V016__course_center.sql`，同步 `start.bat`、`docker-compose.yml`、README 与 `docs/BUSINESS_API.md`（C2 节）。`course` 增加封面/分类/授课教师/授课机构/负责人/课程规则/推荐/版本字段；新增 `course_school` 记录多学校分别开放（V016 回填既有 OPEN 课程原学校）；`course_question_bank` 增加解析/难度/标签/知识点；`course_attempt` 增加 `saved_at,saved_by`，新增逐题评分表 `course_attempt_item` 与成绩修改记录表 `course_score_change`。后端 `CourseMapper`/`CourseService`/`CourseController` 支持课程信息字段、编辑页课时顺序调整与视频地址探测（`POST /api/course/courses/check-video`）、平台管理员按学校开放（`PUT /{id}/schools`、`GET /schools`）、复制新版本草稿（`POST /{id}/new-version`）、主观题逐题评分先保存后发布（`POST /{id}/attempts/{attemptId}/save`、`GET .../items`、`GET .../changes`，`publish` 的 `manualScore` 改为可选）、多学校学生选课与工作台汇总；学生完成必修课时及成绩及格发放证书时补充站内消息。`QuestionBankMapper`/`QuestionBankService`/`QuestionBankController` 支持题库管理筛选列表（`GET /api/course/question-bank/manage`）、启用（`PUT /{id}/enable`）、扩展属性与 Excel 可选列（题目解析/难度/标签/知识点）。前端 `CoursePage.vue` 增加分类/教师/状态筛选、课程信息与封面展示、多学校开放设置、创建新版本、开放学校列表；`CourseEditor.vue` 增加课程信息字段、课时上移下移与检查视频；`CourseGrades.vue` 改为逐题评分、保存/发布分离与修改记录展示；新增 `/question-bank` 题库管理页（`QuestionBankPage.vue`）、路由、导航与学生拦截；`ModuleBoard.vue` 支持 `filterFn`、`hoursLabel`、`#filters`/`#meta` 插槽；`api.js` 补充题库接口。验证：`frontend` 的 `npm run build` 通过；`javac --release 17` 编译后端主代码与测试代码通过；MyBatis `Configuration.addMapper` 解析全部 Mapper（含课程与题库）共 260 条语句通过。本机 MySQL root/123456 仍被拒，未执行 V016 迁移与集成测试，未在浏览器联调；待用户提交并由 Actions 部署验证。

### 2026-12-21 公益实践第二批增强（V015）

按差距清单继续补齐公益实践：新增 `backend/src/main/resources/db/core/V015__practice_enhance.sql`，同步 `start.bat`、`docker-compose.yml`、`application-test.yml` 与 README。`practice_project` 增加负责人、完成要求、允许材料类型、是否发放证书、签到码及有效期，状态扩展 `CANCELLED`/`TERMINATED`，`practice_award.certificate_no` 允许为空；新增多参与单位 `practice_project_unit`、状态时间线 `practice_timeline`、过程记录 `practice_record`、正式成果 `practice_outcome`；`practice_import_batch` 增加批次类型/状态，`practice_external_hours` 增加来源类型与审核字段。后端新增 `PracticeExtMapper`、`PracticeExtraController`、`PracticeProjectFileAccess`、`PracticeRecordFileAccess`、`PracticeOutcomeFileAccess` 与 `QrCodes`（新增依赖 `com.google.zxing:core:3.5.3`）；`PracticeService` 支持项目扩展字段、多参与单位、取消/终止、时间线、项目附件、过程记录、正式成果提交/独立审核/归档、成果展示中心、二维码签到码生成与凭码签到、证书开关；`PracticeImportService` 支持线下时长单条录入与 Excel 批量录入、独立审核、按学号+活动名称+完成时间联合判重、重复覆盖、批次撤回（时长与档案查询自动重算）；`ArchiveMapper`、`StatsMapper` 与导入汇总只统计审核通过的有效记录；`CertificateMapper` 排除无证书编号记录。前端 `PracticePage.vue` 增加项目负责人/多单位/完成要求/材料类型/证书开关、时间线、项目附件、二维码签到、过程记录与正式成果操作；`PracticeImports.vue` 增加线下时长录入、审核列表、导入类型与模板、覆盖选项及批次撤回；新增 `/practice-outcomes` 成果展示中心页面（`OutcomesPage.vue`）与导航入口；站内消息支持跳转 `/archive`、`/certificates`。验证：`frontend npm run build` 通过；本机 JDK 25 以 `javac --release 17` 编译后端主代码通过（无 Maven/MySQL，未运行集成测试，未执行迁移）；尚未在浏览器联调，待提交后由 GitHub Actions 部署验证 V015 与二维码依赖。

### 2026-12-21 补齐档案、统计、证书管理与实践线上/线下模式

按差距清单第一批补齐核心验收功能，新增 V014（`sys_user` 专业/年级/入学年份，`practice_project.mode` 线上/线下），并同步 `start.bat`、`docker-compose.yml`、`application-test.yml` 与 README。新增公共只读报表包：`core/archive`（`/api/archive/me`、`/students`、`/students/{id}`、`/export`，按组织范围查询学生档案并导出 XLSX）、`core/stats`（`/api/stats/overview`、`/export`，公益实践/课程统计与学院排名、月度时长）、`core/certificate`（`/api/certificates` 与详情，汇总实践/课程证书及撤回状态）；公共层报表只读访问业务表，不写业务数据。公益实践区分 `OFFLINE`/`ONLINE`：线上项目报名后直接提交成果，线下项目仍需签到。允许平台超级管理员在平台根组织创建第二个平台管理员，解决“创建人不能审核自己的项目”无法审批的问题；人员编辑可维护学生专业、年级、入学年份；课程开放、交卷时补充站内消息，消息可跳转 `/practice?projectId=` 与 `/course?courseId=` 定位业务详情；修正 `ModuleSwitchTest` 未关闭资源模块的断言。前端新增 `/archive`、`/stats`、`/certificates` 页面及导航。验证：`frontend` 的 `npm run build` 通过；本机用 `javac --release 17` 编译后端主代码与测试代码通过（无 Maven，未运行测试）；尚未在浏览器和真实数据库联调，待 Actions 部署验证迁移。

### 2026-12-21 修复后端编译失败

自动部署已能把代码送到服务器并进入 Docker 构建，Maven 编译报错：`QuestionBankService.java:[157,67] exception org.apache.poi.openxml4j.exceptions.InvalidFormatException is never thrown in body of corresponding try statement`。`WorkbookFactory.create(InputStream)` 只声明 `IOException` 和运行时异常，`InvalidFormatException` 不会在该 try 块抛出。移除 `QuestionBankService` 与 `PracticeImportService` 两处 catch 中的 `InvalidFormatException`，保留 `IOException | RuntimeException`。本地无 JDK 17/Maven，未编译，由下一次 Actions 构建验证。

### 2026-12-21 自动部署改为 runner 打包 bundle 经 SSH 传输

GitHub Actions 日志显示 SSH 已连上服务器，失败发生在服务器 `git pull`：`RPC failed; curl 56 GnuTLS recv error (-110): The TLS connection was non-properly terminated.` / `fatal: expected flush after ref listing`，即 ECS 经 HTTPS 访问 GitHub 时 TLS 被中断，与 Secrets、SSH、部署脚本无关。将 `.github/workflows/deploy-production.yml` 改为先 `actions/checkout`（`fetch-depth: 0`），在 runner 上 `git bundle` 打包目标提交（服务器已有旧提交时用增量 bundle，否则全量），SCP 传至 `/tmp`（失败重试 3 次），在服务器 `git fetch` + `git merge --ff-only <sha>` 后再执行 `deploy/auto-deploy.sh`；服务器不再需要连 GitHub。同步更新 `deploy/README.md`。已用本地仓库验证 bundle 创建、fetch 与 fast-forward，并做 `bash -n` 语法检查；尚未重新推送触发 Actions 实测。

### 2026-12-21 教学资源扩展第一阶段

补齐可选资源模块的后端控制器、文件访问策略和前端管理/浏览页面。资源支持草稿编辑、附件上传、审核及站内消息、按组织范围检索、PDF/PNG/JPEG 授权预览、附件下载、收藏、评分、已审核课程关联和预览/下载统计；V013 接入本地启动、Compose、自动部署基线识别和文档。修正资源单条查询的用户参数和待审统计的 MyBatis 动态 SQL；限制只有已发布资源可收藏或评价。还核对了实践导入和题库导入的组织授权，修正 Excel 题库选项中间空白导致答案位次错移的问题。涉及 `backend/src/main/java/edu/platform/core/file/`、`backend/src/main/java/edu/platform/modules/`、`backend/src/main/resources/db/`、`frontend/src/modules/`、`frontend/src/core/`、`start.bat`、`docker-compose.yml`、`deploy/auto-deploy.sh`、README 与接口文档。`git diff --check` 和 `frontend` 的 `npm run build` 通过；本机未找到 Maven/JDK 17，未能编译后端。未运行测试、未应用迁移。代码和文档均保留在工作区，由用户自行分阶段提交；未推送或部署。



### 2026-12-17 同步新代码压缩包并保留乱码修复

将 `Integrated-platform1-main.zip` 的新增改动合入当前仓库，同时保留此前已提交的启动纠偏与 `utf8mb4` 字符集修复：保留 `core/system/StoredTextRepair`、`StoredTextRepairTest`、各 SQL 脚本与 `application.yml` 中的 `SET NAMES utf8mb4` / `utf8mb4_0900_ai_ci`；合入手机号验证码登录（`AuthController`、`AuthInterceptor`、`AuthService`、`AuthFlowTest`、`docs/API_CONTRACT.md`、`frontend/src/core/api.js`、`LoginPage.vue`、`README.md`、`AGENTS.md` 正文登录说明）与新增文档 `一体化教学平台_需求分析+ER图+接口命名.docx`；按确认将 `application.yml` 默认数据源更新为 `127.0.0.1:3306/teaching`（`root`/`123456`，保留 `DB_*` 环境变量覆盖与 `SET NAMES utf8mb4`），并同步更新其余文件换行符及本地构建/IDE 缓存目录。验证：JDK 17 下在 `frontend` 执行 `npm run build` 通过；连接本机临时 `127.0.0.1:33769` MySQL 8 测试实例执行 `mvn -o -B -ntp -f backend/pom.xml test`，44 项测试全部通过（含验证码登录 2 项与 `StoredTextRepairTest` 1 项）。未在浏览器做端到端交互回归，未连接 3306 业务库运行应用。

### 2026-12-17 本机数据源切换与数据库修复

本机没有原开发机的 `D:\DevEnv` 工具链，`start.bat` 不可用；本机 MySQL 8.4 服务运行在 3306（root 密码 123456）。将 `application.yml` 数据源默认值从 `127.0.0.1:3307/teaching`（teaching/空密码）改为 `127.0.0.1:3306/teaching`（root/123456），仍保留 `DB_URL`/`DB_USERNAME`/`DB_PASSWORD` 环境变量覆盖，不写死明文（默认值仅本机演示）。原因：此前手工改过的配置用不存在的 `teaching` 用户连 3306，Access denied，健康检查 `database DOWN`。已在本机 3306 创建 `teaching` 库并执行 V001–V006 与演示数据。验证：临时以 8088 启动后端，`GET /api/system/health` 返回 `database UP`，随后停掉验证实例。注意：集成测试仍默认连接 33769 隔离实例（root 空密码），该实例不随系统启动，如未运行需先启动或设置 `TEST_DB_*`。

### 2026-12-17 手机号验证码登录入口（FR-01 收尾）

按需求说明书 FR-01 补齐验证码入口：登录页增加「密码登录/验证码登录」切换，`POST /api/auth/sms-code` 仅对已登记手机号生效（未登记返回 400，任何路径不创建账号），`POST /api/auth/sms-login` 用实训固定测试码 `123456`（后端控制台模拟发送，需求 2.2 允许）登录，与密码登录共用停用、无授权拒绝和首次改密规则，不绕过强制改密。用户名/手机号+密码登录、首次强制改密、用户改密、管理员重置、启停不删业务数据此前已实现，本轮未改动，仅验证一致性。涉及 `AuthService`、`AuthController`、`AuthInterceptor`、`AuthFlowTest`、`LoginPage.vue`、`api.js`、`docs/API_CONTRACT.md` A7、`README.md` 及正文登录描述。验证：本机无 JDK 17，用 JDK 25（编译 target 17）`mvn -B -ntp -f backend/pom.xml package` 连接独立 MySQL 8.4 共 43 项通过，新增 2 项（未登记手机号被拒且账号数不变、验证码/停用/无授权/首次改密规则）；`npm run build` 通过。未加发送频率限制、图形验证码或真实短信网关；未在浏览器做端到端验证。

### 2026-12-16 启动时纠正导入乱码

网站上姓名和组织名乱码，是 UTF-8 的 SQL 被 Latin-1 客户端写入数据库，不是页面源码写错。`application.yml` 的连接初始化执行 `SET NAMES utf8mb4`；V001–V006、演示数据和两套业务脚本开头也固定该字符集。`core/system/StoredTextRepair` 只修正十六进制里含 `C3` 的乱码记录，正常中文保持不变。重启已部署的后端后自动生效，用户不用执行 SQL。

### 2026-12-18 开发暂停检查点

按“全部按差距清单逐项推进”开始开发后，完成了课程资料附件上传/授权下载代码、课程明细 CSV 导出代码、实践 V011 第三方时长导入代码和题库 API/Excel 导入/选题代码；题库迁移现为 V012，已接入 `start.bat`、Compose、自动部署、README 与业务 API。题库支持公共、组织和指定课程范围；课程级题库限课程创建人且只在草稿或驳回状态维护。修复课程报名审计中的 `c` 变量引用。工作区所有改动均未提交；原有 `.github/`、deploy、A8 日志和实践跨范围/成果附件改动均保留。尚未运行 `npm run build` 或后端编译；Maven/JDK17 未在已知 `D:\DevEnv` 路径找到；未运行测试、未应用迁移、未部署。继续顺序：静态审查实践导入、题库代码与迁移；补充站内消息和教学资源扩展；更新交接记录；最后做构建与静态检查。

### 2026-12-18 操作日志范围检索

新增管理员可用的 `GET /api/audit-logs`，按当前授权组织分页检索操作、业务类型、操作人和时间范围；新增前端日志页及导航入口。V010 为日志增加组织范围并将历史日志按操作者组织回填，核心账号、组织、附件及业务动作写入目标组织范围；公共查询不依赖可选模块业务表。同步启动脚本、Compose、自动部署迁移识别和 API 文档。前端构建通过；后端 Maven 不在当前环境 PATH，未能编译；未运行测试，未应用到服务器。

### 2026-12-18 公益实践范围扩展

实践项目新增开放组织范围，可设为班级、学院、学校或平台；学生报名时保存其组织，项目列表、工作台待办、成果审核和附件下载按授权范围过滤，避免跨学院/校项目泄露其他组织的参与者信息。V008 增加项目范围字段，V009 增加报名组织字段；兼容历史记录的空值按原班级/当前学生组织解释。管理端新增范围选择并显示项目范围，接口与迁移同步至 `docs/BUSINESS_API.md`、`README.md`、本地启动脚本和 Compose 初始化，自动部署识别未登记迁移。未运行构建或测试，也未在服务器应用迁移。

### 2026-12-18 公益实践成果附件

在现有文件服务上增加模块级业务附件访问策略，实践成果支持一次提交最多 5 个 PNG/JPEG/PDF/DOCX/XLSX 文件，并将文件绑定到该成果版本；成果列表返回文件名、大小和编号，下载时重新校验学生本人或有权管理该班级的教师/管理员。multipart 端点保留 JSON 文字提交兼容性。同步 `PracticeMapper`、`PracticeService`、`PracticeController`、前端成果表单及 `docs/BUSINESS_API.md`、`docs/API_CONTRACT.md`。未运行构建或测试；未完成跨校项目范围与第三方活动/时长导入。

### 2026-12-18 在线课程课时资料链接

根据需求说明书 5.3，为课程课时增加可选 HTTP/HTTPS 资料地址。后端课程创建/编辑校验并持久化 `material_url`，学生选课前不返回资料地址，选课后可从课时学习页打开；管理端可在课程编辑器填写，详情和编辑回显该字段。新增 `modules/course/V007__lesson_material.sql`，同步 `docs/BUSINESS_API.md`、本地启动脚本和 Compose 初始化。尚未运行构建或测试，也未应用迁移到服务器；仍缺少资料文件上传、公共题库、题目导入及管理统计等项目书功能。

### 2026-12-17 准备 GitHub 主分支自动部署

新增 GitHub Actions 的 main 分支推送工作流与 ECS 更新脚本。工作流通过 SSH 调用 `/opt/teaching-platform`，脚本识别 V001–V006 的既有结构、记录迁移台账、备份后执行未应用 SQL，重建前后端并等待数据库健康接口；私钥文件写入前清除 CR 字符。配置与说明位于 `.github/workflows/deploy-production.yml`、`deploy/auto-deploy.sh`、`deploy/README.md`。`git diff --check` 通过；本机 Git Bash 受 Windows 沙箱访问限制，未能执行 `bash -n`。尚未将更新提交到 GitHub、检查 Actions Secret 内容或在服务器验证自动部署。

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
