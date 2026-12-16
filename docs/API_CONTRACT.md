# 公共平台接口契约

开发基线 `0facda5`。本轮按仓库规范先做主框架和 FR-01 密码登录链路。表和接口为本地实现提案，待团队评审，不代表已经冻结。当前代码已按本契约实现 A0 与 A1。

## 功能卡 A0：运行状态

- 负责人：A（公共平台），B 前端，C 验收。使用角色：所有访客。前置：后端启动。
- 步骤、数据来源及状态：公开 `GET /api/system/health`，每次使用数据源执行 `SELECT 1`，不依赖业务表，不写数据。
- 成功为 `200`，data 为 `{backend:"UP",database:"UP"}`；数据库不可用时为 `503`，data 为 `{backend:"UP",database:"DOWN"}`。前端网络失败另行提示后端不可达。
- 验收：启动、停止独立测试库，分别刷新状态页，核对真实状态。

## 功能卡 A1：密码登录与账号生命周期

- 负责人：A（公共平台全栈）。使用角色：平台超级管理员、学校管理员、学院管理员、班级教师、学生。前置：已开户且绑定有效角色及组织，使用同源 Session。
- 业务步骤：用户名或手机号登录 → 首次强制改密 → 查看身份、切换当前授权、主动改密或退出。平台超级管理员可分页查看并停用、启用或重置其他账号。其余角色本轮仅访问本人信息，不开放下级账号管理。
- 状态：仅 `ACTIVE` 可登录。首次或重置后 `mustChangePassword=true`，只可查本人、改密、退出。改密刷新当前会话；改密、重置、启停均递增 `auth_version`，旧会话下次访问失效。`DISABLED` 不删除历史。启停与重置不得对本人操作。
- 验收：验证正常/错误凭据、空值、停用、强制改密、重复状态、旧会话失效、切换授权、非平台角色访问被拒；核对数据库哈希、状态、审计与重新登录结果。
- 不在本轮：验证码入口、组织及用户增改、分级授权管理、导入、文件、工作台、实践及课程。先验收公共平台，再进入业务模块。

### 表结构与关系（`backend/src/main/resources/db/core/V001__identity.sql`）

- `sys_org(id,parent_id,org_type,org_code,org_name,status)`：自关联组织树，父级内编码唯一，平台根组织固定为 1。
- `sys_user(id,username,mobile,real_name,password_hash,user_status,must_change_password,auth_version,school_id,org_id,student_no)`：用户名、非空手机号各自唯一，学校内学号唯一，组织引用 `sys_org`。11 位手机号形式保留给手机号登录。
- `sys_role(id,role_code,role_name,status)`：内置 `PLATFORM_ADMIN`、`SCHOOL_ADMIN`、`COLLEGE_ADMIN`、`TEACHER`、`STUDENT`。
- `sys_user_role(id,user_id,role_id,scope_org_id)`：用户、角色、授权组织联合唯一。按绑定 ID 升序返回有效授权，首项默认选中；平台管理员权限只在平台根组织有效。
- `sys_audit_log(id,actor_user_id,action,biz_type,biz_id,created_at)`：账号操作在同一事务追加，目标为用户 ID，不保存密码和会话。权限表及业务表由后续功能卡另行定义。

### HTTP 约定

响应 `{code,message,data}`，code 与 HTTP 状态一致，成功 `200`。写请求均使用 `application/json`，不开放跨域；无业务结果时 data 为 null。密码 8–64 个字符，UTF-8 最多 72 字节，不能全空白，新旧密码不能相同。Session 使用 HttpOnly Cookie，不在浏览器本地存储密码或身份。

身份 `Identity`：`{id,username,realName,mustChangePassword,activeGrantId,grants:[{id,roleCode,roleName,orgId,orgName}]}`。ID 为数字。前端仅在当前授权为 `PLATFORM_ADMIN` 且已改密时展示账号管理。

- `POST /api/auth/login`：公开，`{account,password}` → Identity。账号或密码错误、账号停用或无有效授权均返回 401。
- `GET /api/auth/me`：已登录 → Identity，每次请求重查账号状态与授权。
- `PUT /api/auth/password`：已登录，`{oldPassword,newPassword}` → Identity。旧密码错误或新旧密码相同返回 400。
- `PUT /api/auth/grant`：已完成改密，`{grantId}` → Identity。仅可选本人有效绑定，否则 403。
- `POST /api/auth/logout`：已登录，`{}` → null，使当前会话失效。
- `GET /api/users/page?page=1&size=10`：平台超级管理员，全平台按 id 升序，page 从 1 起，size 为 1–100，返回 `{total,records:[{id,username,realName,userStatus,mustChangePassword}]}`。
- `PUT /api/users/{id}/status`：平台超级管理员，`{status:"ACTIVE"}` 或 `{status:"DISABLED"}` → null。重复操作 409。
- `PUT /api/users/{id}/password`：平台超级管理员，`{newPassword}` → null。旧密码不可复用，成功后下次登录必须改密。

错误 data 默认 null：400 参数或密码规则错误，401 未登录/会话失效，403 未完成首次改密或无权操作，404 目标不存在，409 状态冲突，415 非 JSON 写请求，503 数据库不可用。页面显示后端 message。

## 第二轮开发卡 · 公共平台 A2–A5

负责人 A。以下均要求已登录且完成改密。沿用上面的响应和错误格式，上传改用 multipart/form-data，成功下载返回二进制。角色只取当前授权，不能把多个授权的范围相加。下文“范围”指平台全部、学校或学院本级及下级、教师授权班级、学生本人。后端先限定范围再分页/统计，前端按当前授权更新入口。A1 的账号安全操作仍仅限平台超级管理员。

### A2 组织架构（FR-02、04、07）

- `GET /api/orgs/tree` 返回范围内的扁平数组 `[{id,parentId,orgType,orgCode,orgName,status}]`，按 id 升序；学生只返回当前班级。授权根的父节点可能不在列表中。
- `POST /api/orgs`、`PUT /api/orgs/{id}` 请求 `{parentId,orgCode,orgName}`，返回单个节点。编码为 1–64 位 ASCII 字母数字、下划线或短横线，名称去首尾空白后 1–100 字符。父级决定类型，严格 PLATFORM → SCHOOL → COLLEGE → CLASS。新增为 ACTIVE；不提供删除或停用。
- 三类管理员只能创建和编辑授权根以下的节点。禁止改层级、跨校移动、使用停用父级或重复同级编码。允许同校换学院，保留 ID 和历史关联；跨范围 403、同级重复 409。写 `sys_org` 与 `sys_audit_log` 同事务。验收：建校、两院多班、换院后重查、重复及越权。

### A3 人员与学生导入（FR-03、04、07）

- `GET /api/users/directory?page=1&size=10&keyword=` 五类角色均可查，学生仅本人，教师仅授权班级；可选 keyword 按用户名、姓名、学号查，分页同 A1。返回 `{total,records:[{id,username,realName,mobile,orgId,orgName,studentNo,schoolStatus,userStatus,roleCodes,editable}]}`，roleCodes 为字符串数组，非管理员不返回他人手机号。
- `POST /api/users` 请求 `{username,realName,mobile,orgId,roleCode,studentNo,password}` → `{id}`。用户名 3–64 位字母数字或 `._-`，不允许 11 位纯数字；手机号可空或 11 位，以 1 开头；姓名 1–100 字符，学号仅学生必填，最长 64。初始密码同 A1，首次必须改密。平台可建学校管理员、学院管理员、教师、学生；学校可建本校学院管理员、教师、学生；学院可建本院教师和学生。授权单位分别为学校、学院、班级、班级。
- `PUT /api/users/{id}` 请求 `{realName,mobile,schoolStatus}` → null。只维护范围内全为下级角色的其他账号，学生 IN_SCHOOL / LEFT，其他人 schoolStatus 为 null。离校是学籍状态，不等于停用。账号归属及角色不通过编辑接口改变。
- `POST /api/users/import`：管理员提交 `file`（.xlsx，≤2 MB，最多 200 条）、`orgId`（班级）、`password`（该批初始密码）。首表首行依次 `用户名`、`姓名`、`学号`、`手机号`，数据列用文本，手机号可空。返回 `{batchId,successCount,failedCount,errors:[{rowNo,message}]}`。格式错误 400；有效行逐行独立提交，行失败不影响其他行。验收：跨校、空行、同校重复学号、重复提交、错误行与成功行混合、重新登录。
- 复用 `sys_user`、`sys_user_role`、`sys_audit_log`；V002 增加 `sys_user.school_status`，批次以 `sys_audit_log` 的导入事件 ID 标识。新增与授权、审计在同一事务，重复 409。

### A4 个人资料附件（FR-05）

- `GET /api/files?userId=...` → `[{id,originalName,fileSize,createdAt}]`；`POST /api/files` multipart `file,userId` → 单条同结构。`GET /api/files/{id}/download` → 附件。本人可读写自己的资料；平台、学校、学院管理员可读写范围内用户资料。教师和学生不得操作他人附件。
- V002 `sys_file` 绑定 `USER` 和 `sys_user.id`。服务器本地目录由 `PLATFORM_FILE_ROOT` 配置；图片 PNG/JPEG、PDF、DOCX、XLSX，单个 ≤10 MB。验收：真实上传下载一致、格式/大小错误、跨范围访问拒绝。其他业务附件接入时须独立校验对应业务。

### A5 工作台与模块入口（FR-06、07）

- `GET /api/dashboard` → `{orgCount,userCount,studentCount,activeCount,pendingPasswordCount,recentActions:[{action,bizType,bizId,createdAt}],modules}`。人数按 A3 范围，组织数按 A2，学生仅看本人班级及本人摘要。待改密人数仅管理员可见，其他角色该字段为 null。最近操作为本人参与的最近 5 条审计，来源 `sys_audit_log`。验收：切换角色后重新查询，新增人员/修改密码后指标变化。
- `modules` 为已启用且已提供工作台入口的业务模块标识数组；前端结合本地开关和实际路由注册。未安装的业务模块不显示入口和模拟待办。
