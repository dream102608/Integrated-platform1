# 公益实践、在线课程与教学资源 · 功能卡

先执行公共 V001、V002、V011，公益实践执行 `db/modules/practice/V003__practice.sql`、V008、V009、V011，
在线课程依次执行 `db/modules/course/V004__course.sql`、`db/modules/course/V005__withdrawal.sql`、V007、V012；可选教学资源执行 `db/modules/resource/V013__teaching_resources.sql`。首期实践、课程和资源各自按开关装配，资源与课程只通过可选接口关联，不互相读写业务表。沿用公共 Session、已改密的
当前授权和 `code/message/data`；写请求用 JSON，成功新建、修改草稿返回 `{id}`，进度返回 `{enrollmentId,lessonId,position,watched}`，其余动作返回 null。
参数错误 400，角色或组织不符 403，不存在/学生不可见 404，状态冲突或重复操作 409。
两套入口分别为 `/practice` 和 `/course`，工作台依据后端模块注册和前端开关共同展示。
资源入口为 `/resources`；后端由 `MODULES_RESOURCE_ENABLED` 独立控制，资源模块关闭时不查询资源表。

## B · 公益实践（负责人 B）

教师或管理员为管辖班级建项目，创建人负责修改、提交；范围内其他管理员审核，驳回须说明原因。
通过即发布。班内在校学生报名，签到后提交文字成果，驳回可重交。范围内教师或管理员核实成果；
不得审核本人。通过即登记一次时长和证书；无待审成果后可归档，归档后不能新增、改动成果。
项目可设置班级、学院、学校或平台开放范围，项目归属班级仍用于负责人管理；审批范围由所选范围内的管理员负责。学生可参加范围覆盖本人班级的已发布项目；管理员/教师只查看自己授权组织内的参与者，学生只看自己的参与记录。

- `GET /api/practice/projects`：返回项目列表，含 `id,classId,className,scopeOrgId,scopeOrgName,title,description,hours,startsAt,endsAt,creatorId,status,reason,participants`。参与项含学生、签到时间、最新成果与附件、审核状态、意见、证书编号和发放时间。
- `POST /api/practice/projects`、`PUT /api/practice/projects/{id}`：`{classId,scopeOrgId,title,description,hours,startsAt,endsAt}`，时间使用本地 ISO 日期时间；仅草稿或驳回能修改，不能改归属班级，开放范围须包含归属班级并在当前授权内。
- `POST /api/practice/projects/{id}/submit-review`、`/review`（`{approved,reason}`）、`/archive`：DRAFT / REJECTED → PENDING → PUBLISHED 或 REJECTED，发布后归档 ARCHIVED。
- `POST /api/practice/projects/{id}/signup`、`/checkin`、`/submissions`：报名不晚于结束，签到在活动时间内，成果可在结束后补交。成果可用 JSON `{content}` 提交文字，也可用 multipart/form-data 的 `content` 和重复 `attachments` 字段上传最多 5 个 PNG/JPEG/PDF/DOCX/XLSX 附件（单个 ≤10 MB，总计 ≤25 MB）。附件绑定到具体提交版本，列表和下载按项目班级范围或本人身份鉴权。
- `POST /api/practice/projects/{id}/participants/{studentId}/review`：`{approved,reason}`。另有 `POST .../participants/{studentId}/checkin` 由管理人员补录。参与状态 SIGNED → CHECKED → SUBMITTED → REJECTED / PASSED。
- `POST /api/practice/import-batches`：平台、学校或学院管理员 multipart 上传 `scopeOrgId,file`，仅接受 ≤10 MB、最多 2000 行 XLSX。首行列顺序固定为 `学号、来源、记录编号、活动名称、时长(小时)、完成时间`；时间可填 `YYYY-MM-DD`、`YYYY-MM-DD HH:mm` 或 Excel 日期。每行独立校验在校学号、范围、时长和日期；`来源+记录编号` 全局去重。返回批次编号及成功、失败、重复数量。
- `GET /api/practice/import-batches`、`GET /api/practice/import-batches/{id}`：管理员查看授权范围内批次与逐行错误；`GET /api/practice/external-hours`：管理员查看当前组织的已导入明细，学生仅看本人记录。记录计入工作台有效实践时长，不生成项目证书。
- V011 新增 `practice_import_batch`、`practice_import_row`、`practice_external_hours`；导入原始文件作为 `PRACTICE_IMPORT` 附件保存，下载仅允许有批次组织授权的管理员。验收：重复来源编号、未知/跨范围/离校学号和错误日期均逐行返回原因；有效行进入学生个人有效时长。
- V003：`practice_project` 一对多 `practice_participant`，每项目每人唯一；`practice_submission` 按轮次保留，`practice_award` 以参与编号为主键，合并有效时长与证书。V008 增加项目组织开放范围，V009 固定报名时组织。验收：审批隔离、重复报名、补交、附件越权下载拒绝、归档冻结、跨组织参与数据隔离、学生档案与证明。

### B2 · 公益实践第二批增强（V015）

- 项目创建/编辑 `Input` 增加可选字段：`leaderId`（负责人，须为在职教师或管理员）、`requirement`（完成要求，≤1000 字）、`allowedTypes`（允许的材料类型数组，取值 PNG/JPEG/PDF/DOCX/XLSX，为空不限）、`issueCertificate`（是否发放证书，默认 true）、`unitIds`（额外参与单位组织 ID 数组，可跨学院/学校）。项目列表返回 `leaderId,leaderName,requirement,allowedTypes,issueCertificate,units,records,outcomes,timeline,attachments`。
- 项目状态扩展 `CANCELLED`（已取消）、`TERMINATED`（已终止）：`POST /api/practice/projects/{id}/cancel`、`POST /api/practice/projects/{id}/terminate`，请求体 `{reason}`，写入时间线并审计。
- 项目附件：`POST /api/practice/projects/{id}/attachments`（multipart，重复 `attachments`，最多 5 个、总计 ≤25 MB，业务类型 `PRACTICE_PROJECT`）；创建人、负责人、授权管理员可上传，学生按项目可见范围下载。
- 活动签到二维码：`POST /api/practice/projects/{id}/checkin-code` 返回 `{code,expiresAt,url}`；`GET /api/practice/projects/{id}/qrcode` 返回 PNG 二维码（编码 `/practice?checkinCode=<code>`）。学生登录后 `POST /api/practice/checkin-by-code`（`{code}`）完成签到，须在活动时间内且已报名未签到。
- 过程记录：`POST /api/practice/projects/{id}/records`（multipart：`title,content,recordedAt?` 与可选 `attachments`，业务类型 `PRACTICE_RECORD`），项目归档/取消/终止后停止新增；学生随项目详情查看。
- 正式成果：`POST /api/practice/projects/{id}/outcomes`（multipart：`title,category,summary` 与可选 `attachments`，业务类型 `PRACTICE_OUTCOME`）；`POST /api/practice/projects/{id}/outcomes/{outcomeId}/review`（`{approved,reason}`，提交人不得自审）；`POST .../outcomes/{outcomeId}/archive`（仅 APPROVED 可归档）。成果展示中心：`GET /api/practice/outcomes?keyword=&collegeOrgId=` 仅返回已发布/已归档项目下 APPROVED/ARCHIVED 的成果及附件；`GET /api/practice/outcomes/colleges` 返回可筛选学院。
- 线下公益时长与独立审核：`GET /api/practice/hour-records?status=&keyword=`、`POST /api/practice/hour-records`（`{studentNo,activityName,hours,completedAt}`，状态 PENDING）、`POST /api/practice/hour-records/{id}/review`（`{approved,reason}`，通过后才计入档案/统计/工作台，并发送站内消息）。`practice_external_hours` 增加 `entry_type,approval_status,submitted_by,reviewed_by,reviewed_at,review_reason`；`practice_import_batch` 增加 `batch_type,batch_status`。
- Excel 导入增强：`POST /api/practice/import-batches` 增加可选 `type=EXTERNAL|OFFLINE` 与 `overwrite=true|false`；线下模板 `GET /api/practice/offline-template`（列：学号、活动名称、时长(小时)、完成时间）。按学号+活动名称+完成时间联合判重；`overwrite=true` 覆盖已有记录；线下导入默认待审核。`POST /api/practice/import-batches/{id}/revoke` 撤回批次并撤销该批次全部有效记录，累计时长由查询实时重算。
- 证书开关关闭时，成果审核通过仍登记 `practice_award.hours`，但 `certificate_no` 为空；证书列表与详情自动排除无编号记录。

## C · 在线课程（负责人 C）

教师或管理员按授权班级建课；管理员不能审核本人创建的课程。审核通过后由平台或本校管理员开放给课程所属学校。
在校学生选课，按课时看视频（进度与断点分开），完成所有必修后提交固定试卷。
客观题自动判分，主观题人工评分，发布后学生才能看到成绩，未通过可重考。发布及格成绩时一次性授予时长和证明。
教师仅管理授权班级，跨班学生由有管辖权的管理员处理。已选课的兼任教师不能切换身份查看该课程的管理详情。

- `GET /api/course/courses`：返回 `id,classId,className,schoolId,creatorId,title,description,hours,passScore,status,reason,lessons,questions,materials,enrollments`。学生只见本校 OPEN 课程及本人报名；选课前不返回视频或资料文件，完成必修前不返回试卷，学生永不返回标准答案或未发布分数。
- `POST /api/course/courses`、`PUT /api/course/courses/{id}`：`{classId,title,description,hours,passScore,lessons:[{chapter,title,url,materialUrl,duration,required}],questions:[{type,prompt,options,answer,points}]}`。课时按提交顺序，时长为秒；视频地址必填，`materialUrl` 为可选 HTTP/HTTPS 资料链接；题型 SINGLE、MULTIPLE、BOOLEAN、TEXT；选择题答案为选项字母（多选按顺序拼接），判断用 A/B，主观题留空；总分 100。未选课学生不返回视频或资料地址。
- `POST /api/course/courses/{id}/submit-review`、`/review`（`{approved,reason}`）、`/open`：DRAFT / REJECTED → PENDING → PUBLISHED 或 REJECTED，学校开放后 OPEN。编辑规则同实践。
- `POST /api/course/courses/{id}/enroll`、`/progress`（`{lessonId,position,seconds}`，开始/恢复播放时 seconds=0，后续按服务端已过时间限额累计，不按拖动位置给时长）。
- `POST /api/course/courses/{id}/attempts`：`{answers:[字符串]}`，按题序交卷。`POST /api/course/courses/{id}/attempts/{attemptId}/publish`：`{manualScore}` 为主观题合计，无主观题为 0。发布后不可重复发放。
- `POST /api/course/courses/{id}/materials`：课程创建人对草稿或驳回课程 multipart 上传 `uploads`（1–5 个文件，单个 ≤10 MB、合计 ≤25 MB）；同一课程范围内管理员及已选课学生可下载。文件返回 `materials:[{id,originalName,fileSize,createdAt}]`。
- 管理端课程开放后显示真实选课人数和有效证明数，并可将当前授权范围的学习秒数、必修总秒数、考试状态/成绩、有效时长、证书和发证时间导出为 CSV。
- `GET /api/course/question-bank?courseId=...`：教师及管理员获取公共题库、当前授权范围内的组织题库和指定课程题库。`POST /api/course/question-bank`、`PUT /api/course/question-bank/{id}` 单条维护题目；`PUT /api/course/question-bank/{id}/disable` 停用题目。`ownerOrgId` 与 `courseId` 只能指定一个：只有平台管理员可维护公共题目；组织题库按当前授权限域；课程题库仅课程创建人在草稿或驳回状态可维护。
- `POST /api/course/question-bank/import`：multipart `file` 为 XLSX，`ownerOrgId`、`courseId` 可选且最多一个；两项都省略表示公共题库，仅平台管理员可用。表头固定为 `题型、题干、选项A、选项B、选项C、选项D、正确答案、默认分值`，最多 500 行；支持 SINGLE、MULTIPLE、BOOLEAN、TEXT，逐行校验、按题型和题干去重并返回错误行。课程编辑时可将公共、组织或当前课程题库题目加入固定试卷，作为课程试题副本。
- `POST /api/course/courses/{id}/attempts/{attemptId}/withdraw`：范围内管理员提交 `{reason}` 撤回最新一次已发布成绩；保留原答卷、成绩和发放历史，同时作废对应时长与证书。学生可重考，旧答卷不可直接再发布。
- V004：`course` 一对多 `course_lesson`、`course_question`、`course_enrollment`；每选课记录关联各课时 `course_progress` 和多次 `course_attempt`；`course_award` 关联答卷。V005 为成绩和发放记录增加撤回字段，同一选课最多一条有效发放。V007 为课时增加可选资料链接，V012 增加公共和组织题库。验收：驳回、学校隔离、断点与必修门槛、客观和人工分数、失败重考、重复提交和发放、撤回重考。

### C2 · 在线课程第三批增强（V016）

- 课程信息扩展：`Input` 增加可选字段 `coverUrl`（HTTP/HTTPS 封面图）、`category`、`teacherName`、`institution`、`leaderName`、`rules`、`recommended`。课程返回增加 `coverUrl,category,teacherName,institution,leaderName,rules,recommended,version,schools`。列表支持前端按分类/教师/机构筛选，学生按“未选课/学习中/待出分/已结课”筛选，教师按课程状态筛选。
- 课时顺序：编辑时提交的 lessons 顺序即发布顺序，课程编辑页提供上移/下移；`POST /api/course/courses/check-video`（`{url}`，仅教师及管理员）对视频地址发出 HEAD/GET Range 探测并返回 `{reachable,status,contentType,message}`。
- 多学校分别开放：`POST /api/course/courses/{id}/open` 将课程开放给原开课学校并写入 `course_school`；平台管理员可 `PUT /api/course/courses/{id}/schools`（`{schoolIds:[...]}`）增减开放学校（原开课学校不可移除）；`GET /api/course/courses/schools` 返回启用学校列表。学生选课与列表可见性按原校或 `course_school` 判断，开放后分别向各校在校学生生效。
- 课程版本：`POST /api/course/courses/{id}/new-version` 由创建人对 PUBLISHED/OPEN 课程复制出 DRAFT 新版本（`version+1`），复制课时与试题；旧版本及既有选课、进度、成绩保留不变。
- 题库扩展：`questionBank` 题目增加 `explanation,difficulty(EASY/MEDIUM/HARD),tags,knowledge,status,ownerName,courseTitle`。`GET /api/course/question-bank/manage?type=&difficulty=&status=&keyword=` 返回公共题库、授权组织题库及本人课程题库（含已停用）；`PUT /api/course/question-bank/{id}/enable` 重新启用；停用与启用仍限创建人。Excel 模板在原 8 列后新增可选列 `题目解析、难度、标签、知识点`，导入结果 `errors:[{rowNo,message}]` 用于逐行展示。
- 评分先保存后发布：`POST /api/course/courses/{id}/attempts/{attemptId}/save`（`{items:[{questionId,score}],reason?}`）为每道主观题逐题评分并保存草稿，不改 `published_at`、不发时长；`GET .../attempts/{attemptId}/items` 返回逐题得分，`GET .../attempts/{attemptId}/changes` 返回评分/修改记录 `[{id,actorName,beforeScore,afterScore,reason,createdAt}]`。`POST .../publish` 的 `manualScore` 改为可选：未传时使用已保存评分；发布时若总分与已保存不同也会记录修改。
- 站内消息：学生完成全部必修课时后发送“已满足考试条件”；成绩发布且及格时额外发送“证书已生成”，包含证书编号。
- V016 新增 `course_school`、`course_attempt_item`、`course_score_change`，为 `course`、`course_question_bank`、`course_attempt` 增加相应字段；前端新增 `/question-bank` 题库管理页。

所有关键动作在同一事务写 `sys_audit_log`。档案中的证书支持通过浏览器打印或另存 PDF。导出时重新查询权限范围内的列表，仅下载当前筛选结果中有效的时长与证书明细（CSV）。

## 公共站内消息

- `GET /api/notifications`：只返回当前账号最新 100 条消息和未读数 `{records:[{id,category,title,message,bizType,bizId,createdAt,readAt}],unreadCount}`。
- `POST /api/notifications/{id}/read`：仅将本人未读消息标为已读；重复操作返回 409，其他账号的消息按 404 处理。`POST /api/notifications/read-all` 将本人全部未读消息标为已读。
- 目前在实践项目审核、学生报名/提交成果/成果审核，以及课程审核、学生选课/成绩发布/成绩撤回和资源审核时生成通知，通知写入与业务状态变更同事务。通知只含业务标题、操作提示和必要驳回/撤回原因，不包含账号或附件敏感信息。V011 新建 `sys_notification`。

## 可选教学资源扩展

管理员或教师在当前授权组织下新增资源草稿并上传最多 5 个附件；创建人提交审核，授权管理员由其他人审批，驳回须说明原因。审核通过后学生可按名称、标签和资源类型检索，只能浏览发布给本校或上级组织的资源。

- `GET /api/resources?keyword=&type=`：当前授权工作人员查看授权组织内资源；学生只看到已发布且归属组织为本人班级或上级范围的资源。返回基础信息、附件元数据、课程关联 ID、收藏数、评价均分与数量、本人收藏和评价、真实预览/下载次数。
- `POST /api/resources`、`PUT /api/resources/{id}`：`{ownerOrgId,title,resourceType,description,tags}`。名称 1–120 字，类型 1–40 位汉字/字母/数字/下划线/短横线，说明 1–2000 字，标签不超过 500 字；资源创建人只能在草稿或驳回状态编辑。
- `POST /api/resources/{id}/files`：创建人对草稿或驳回资源 multipart 上传重复字段 `uploads`，1–5 个 PNG/JPEG/PDF/DOCX/XLSX 文件，单个 ≤10 MB、合计 ≤25 MB。附件下载需重新校验学生发布可见范围或工作人员授权范围。
- `POST /api/resources/{id}/submit-review`、`/review`（`{approved,reason}`）：DRAFT / REJECTED → PENDING → PUBLISHED 或 REJECTED；创建人不能审核本人资源。审核结果写入资源审核历史并向创建人发送站内消息。
- `GET /api/files/{id}/preview` 只内联预览 PDF、PNG、JPEG；`GET /api/files/{id}/download` 以附件方式下载。已完成校验的预览和下载会分别写入 `resource_usage_log`，用户不能通过直接猜测文件 ID 绕过资源范围。
- `PUT /api/resources/{id}/favorites`、`DELETE .../favorites` 收藏或取消收藏；`POST /api/resources/{id}/reviews` 请求 `{rating,comment}`，评分 1–5，每人一条可更新评价。收藏和评价只允许已发布资源。
- `POST /api/resources/{id}/courses/{courseId}`、`DELETE .../courses/{courseId}`：资源创建人可关联非停用资源与已审核课程；课程模块关闭时关联入口不可用。资源归属范围必须覆盖课程班级，操作者同时拥有课程班级管理权。
- `GET /api/resources/stats`：工作人员在当前授权范围查询资源总量、待审量、发布量、预览/下载总次数、评价均分和数量。
- V013 新建资源、审核历史、收藏、评价、使用日志和课程关联表。状态、权限与组织范围在后端校验；关闭模块不删表。
