# 公益实践与在线课程 · 首期功能卡

先执行公共 V001、V002，公益实践执行 `db/modules/practice/V003__practice.sql`，
在线课程依次执行 `db/modules/course/V004__course.sql`、`db/modules/course/V005__withdrawal.sql`。模块互不读写对方的数据。沿用公共 Session、已改密的
当前授权和 `code/message/data`；写请求用 JSON，成功新建、修改草稿返回 `{id}`，进度返回 `{enrollmentId,lessonId,position,watched}`，其余动作返回 null。
参数错误 400，角色或组织不符 403，不存在/学生不可见 404，状态冲突或重复操作 409。
两套入口分别为 `/practice` 和 `/course`，工作台依据后端模块注册和前端开关共同展示。

## B · 公益实践（负责人 B）

教师或管理员为管辖班级建项目，创建人负责修改、提交；范围内其他管理员审核，驳回须说明原因。
通过即发布。班内在校学生报名，签到后提交文字成果，驳回可重交。范围内教师或管理员核实成果；
不得审核本人。通过即登记一次时长和证书；无待审成果后可归档，归档后不能新增、改动成果。
按当前班级展示，学生只能看到已发布项目和本人参加过的归档项目，参与记录仅本人可见。

- `GET /api/practice/projects`：返回项目列表，含 `id,classId,className,title,description,hours,startsAt,endsAt,creatorId,status,reason,participants`。参与项含学生、签到时间、最新成果与审核状态、意见、证书编号和发放时间。
- `POST /api/practice/projects`、`PUT /api/practice/projects/{id}`：`{classId,title,description,hours,startsAt,endsAt}`，时间使用本地 ISO 日期时间；仅草稿或驳回能修改，不能改班级。
- `POST /api/practice/projects/{id}/submit-review`、`/review`（`{approved,reason}`）、`/archive`：DRAFT / REJECTED → PENDING → PUBLISHED 或 REJECTED，发布后归档 ARCHIVED。
- `POST /api/practice/projects/{id}/signup`、`/checkin`、`/submissions`（`{content}`）：报名不晚于结束，签到在活动时间内，成果可在结束后补交。
- `POST /api/practice/projects/{id}/participants/{studentId}/review`：`{approved,reason}`。另有 `POST .../participants/{studentId}/checkin` 由管理人员补录。参与状态 SIGNED → CHECKED → SUBMITTED → REJECTED / PASSED。
- V003：`practice_project` 一对多 `practice_participant`，每项目每人唯一；`practice_submission` 按轮次保留，`practice_award` 以参与编号为主键，合并有效时长与证书。验收：审批隔离、重复报名、补交、审核重放、归档冻结、学生档案与证明。

## C · 在线课程（负责人 C）

教师或管理员按授权班级建课；管理员不能审核本人创建的课程。审核通过后由平台或本校管理员开放给课程所属学校。
在校学生选课，按课时看视频（进度与断点分开），完成所有必修后提交固定试卷。
客观题自动判分，主观题人工评分，发布后学生才能看到成绩，未通过可重考。发布及格成绩时一次性授予时长和证明。
教师仅管理授权班级，跨班学生由有管辖权的管理员处理。已选课的兼任教师不能切换身份查看该课程的管理详情。

- `GET /api/course/courses`：返回 `id,classId,className,schoolId,creatorId,title,description,hours,passScore,status,reason,lessons,questions,enrollments`。学生只见本校 OPEN 课程及本人报名；选课前不返回视频地址，完成必修前不返回试卷，学生永不返回标准答案或未发布分数。
- `POST /api/course/courses`、`PUT /api/course/courses/{id}`：`{classId,title,description,hours,passScore,lessons:[{chapter,title,url,duration,required}],questions:[{type,prompt,options,answer,points}]}`。课时按提交顺序，时长为秒；题型 SINGLE、MULTIPLE、BOOLEAN、TEXT；选择题答案为选项字母（多选按顺序拼接），判断用 A/B，主观题留空；总分 100。
- `POST /api/course/courses/{id}/submit-review`、`/review`（`{approved,reason}`）、`/open`：DRAFT / REJECTED → PENDING → PUBLISHED 或 REJECTED，学校开放后 OPEN。编辑规则同实践。
- `POST /api/course/courses/{id}/enroll`、`/progress`（`{lessonId,position,seconds}`，开始/恢复播放时 seconds=0，后续按服务端已过时间限额累计，不按拖动位置给时长）。
- `POST /api/course/courses/{id}/attempts`：`{answers:[字符串]}`，按题序交卷。`POST /api/course/courses/{id}/attempts/{attemptId}/publish`：`{manualScore}` 为主观题合计，无主观题为 0。发布后不可重复发放。
- `POST /api/course/courses/{id}/attempts/{attemptId}/withdraw`：范围内管理员提交 `{reason}` 撤回最新一次已发布成绩；保留原答卷、成绩和发放历史，同时作废对应时长与证书。学生可重考，旧答卷不可直接再发布。
- V004：`course` 一对多 `course_lesson`、`course_question`、`course_enrollment`；每选课记录关联各课时 `course_progress` 和多次 `course_attempt`；`course_award` 关联答卷。V005 为成绩和发放记录增加撤回字段，同一选课最多一条有效发放。验收：驳回、学校隔离、断点与必修门槛、客观和人工分数、失败重考、重复提交和发放、撤回重考。

所有关键动作在同一事务写 `sys_audit_log`。档案中的证书支持通过浏览器打印或另存 PDF。导出时重新查询权限范围内的列表，仅下载当前筛选结果中有效的时长与证书明细（CSV）。
