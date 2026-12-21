<script setup>
import { computed, onMounted, ref } from 'vue'
import { ArrowRight, Calendar, Reading, Refresh } from '@element-plus/icons-vue'
import { getDashboard, users } from '../api'
import { moduleRoutes } from '../modules'
import { schoolStatuses } from '../management'
import { activeGrant, canManageDirectory, canManageUsers, identity, useAction } from '../session'

const dashboard = ref(null)
const student = ref(null)
const { pending, error, run } = useAction()
const role = computed(() => activeGrant.value?.roleCode)
const titles = {
  PLATFORM_ADMIN: '平台工作台', SCHOOL_ADMIN: '学校工作台', COLLEGE_ADMIN: '学院工作台',
  TEACHER: '我的班级', STUDENT: '我的学籍',
}
const orgLinks = { PLATFORM_ADMIN: '管理学校', SCHOOL_ADMIN: '管理学院', COLLEGE_ADMIN: '管理班级' }
const actionNames = {
  PASSWORD_CHANGED: '修改密码', PASSWORD_RESET: '重置密码',
  ACCOUNT_DISABLED: '停用账号', ACCOUNT_ENABLED: '启用账号',
  ORG_CREATED: '新增组织', ORG_UPDATED: '编辑组织',
  USER_CREATED: '新增人员', USER_UPDATED: '编辑人员',
  INVITE_ISSUED: '签发学生注册邀请', STUDENT_REGISTERED: '完成学生注册',
  STUDENT_IMPORT: '导入学生', FILE_UPLOADED: '上传附件',
  PRACTICE_SAVED: '保存实践项目', PRACTICE_SUBMITTED: '提交项目审批', PRACTICE_REJECTED: '驳回项目',
  PRACTICE_PUBLISHED: '发布实践项目', PRACTICE_ARCHIVED: '归档实践项目', PRACTICE_SIGNED: '报名实践',
  PRACTICE_CHECKED: '实践签到', RESULT_SUBMITTED: '提交成果', RESULT_REJECTED: '驳回成果',
  RESULT_PASSED: '通过成果并发放时长', COURSE_SAVED: '保存课程', COURSE_SUBMITTED: '提交课程审批',
  COURSE_PUBLISHED: '通过课程审批', COURSE_REJECTED: '驳回课程', COURSE_OPENED: '开放课程',
  COURSE_ENROLLED: '选课', EXAM_SUBMITTED: '提交答卷', SCORE_PUBLISHED: '发布成绩', COURSE_AWARDED: '发放课程时长',
  SCORE_WITHDRAWN: '撤回成绩', COURSE_REVOKED: '撤回课程时长和证书',
  RESOURCE_SAVED: '保存教学资源', RESOURCE_SUBMITTED: '提交资源审核',
  RESOURCE_PUBLISHED: '通过资源审核', RESOURCE_REJECTED: '驳回教学资源', RESOURCE_FILES_UPLOADED: '上传资源附件',
}
const targetNames = {
  USER: '用户', ORG: '组织', FILE: '附件', STUDENT_IMPORT: '导入批次', PROJECT: '项目',
  PARTICIPANT: '参与记录', COURSE: '课程', RESOURCE: '教学资源', ENROLLMENT: '选课记录', ATTEMPT: '答卷',
}

// 两端同时启用才显示入口。公共页面不直接引用任何业务模块组件或接口。
const entries = computed(() => moduleRoutes
  .filter(route => dashboard.value?.modules.includes(route.meta.moduleId))
  .map(route => ({ route, summary: dashboard.value.summaries?.[route.meta.moduleId] })))

function load() {
  return run(async () => {
    // 学生名录的范围只有本人，学号、学籍从这里读取，不能由全班人数推断。
    const [summary, directory] = await Promise.all([
      getDashboard(),
      role.value === 'STUDENT' ? users.directory(1, 1) : null,
    ])
    student.value = directory?.records.find(person => person.id === identity.value.id)
    dashboard.value = summary
  })
}

onMounted(load)
</script>

<template>
  <section class="panel overview">
    <div class="heading">
      <div>
        <h1>{{ titles[role] }}</h1>
        <p class="muted">{{ identity.realName }} · {{ activeGrant.roleName }} · {{ activeGrant.orgName }}</p>
      </div>
      <el-button :icon="Refresh" :loading="pending" @click="load">刷新</el-button>
    </div>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-else-if="!dashboard" class="empty" role="status">正在加载工作台…</p>
    <template v-if="dashboard">
      <template v-if="role === 'STUDENT'">
        <dl v-if="student" class="summary student">
          <div><dt>姓名</dt><dd>{{ student.realName }}</dd></div>
          <div><dt>学号</dt><dd>{{ student.studentNo || '未登记' }}</dd></div>
          <div><dt>所属班级</dt><dd>{{ student.orgName }}</dd></div>
          <div><dt>学籍状态</dt><dd>{{ schoolStatuses[student.schoolStatus] || '未登记' }}</dd></div>
        </dl>
        <p v-else class="empty">未查到本人的学籍信息，请联系管理员。</p>
      </template>
      <dl v-else class="summary">
        <div v-if="canManageDirectory"><dt>组织数</dt><dd>{{ dashboard.orgCount }}</dd></div>
        <div><dt>{{ role === 'TEACHER' ? '班级成员' : '人员总数' }}</dt><dd>{{ dashboard.userCount }}</dd></div>
        <div><dt>学生人数</dt><dd>{{ dashboard.studentCount }}</dd></div>
        <div><dt>已启用账号</dt><dd>{{ dashboard.activeCount }}</dd></div>
      </dl>
    </template>
  </section>

  <!-- 只显示当前授权下已经启用的模块。两个方向分别统计，避免把撤回的课程时长计入档案。 -->
  <section v-if="entries.length" class="modules" aria-label="业务待办">
    <router-link v-for="{route, summary} in entries" :key="route.path" class="panel module" :to="route.path">
      <component :is="route.meta.moduleId === 'practice' ? Calendar : Reading" class="module-icon" aria-hidden="true" />
      <div>
        <h2>{{ route.meta.title }}</h2>
        <p v-if="summary?.validHours != null" class="muted">
          有效时长 {{ summary.validHours }} 小时 · 证明 {{ summary.certificates }} 份
        </p>
      </div>
      <span v-if="summary" class="badge" :class="{ waiting: summary.pending > 0 }">
        {{ summary.pending ? `${summary.pending} 项待办` : '暂无待办' }}
      </span>
      <ArrowRight class="arrow" aria-hidden="true" />
    </router-link>
  </section>

  <div v-if="dashboard" class="workspace">
    <section class="panel">
      <h2>{{ canManageDirectory ? '待处理与常用入口' : '常用入口' }}</h2>
      <!-- 学校、学院管理员可以查看人数并联系辖内人员，不能进入平台账号安全页。 -->
      <router-link v-if="canManageDirectory && dashboard.pendingPasswordCount != null"
        class="pending-link" :to="canManageUsers ? '/users' : '/directory'">
        <span>待改密 <strong>{{ dashboard.pendingPasswordCount }}</strong> 人</span>
        <span>{{ canManageUsers ? '查看账号' : '查看人员' }} ›</span>
      </router-link>
      <router-link v-if="canManageDirectory" class="entry" to="/orgs">
        {{ orgLinks[role] }}<ArrowRight aria-hidden="true" />
      </router-link>
      <router-link v-if="role !== 'STUDENT'" class="entry" to="/directory">
        {{ canManageDirectory ? '人员管理与学生导入' : '查看班级名录' }}<ArrowRight aria-hidden="true" />
      </router-link>
      <router-link class="entry" to="/profile">我的身份与附件<ArrowRight aria-hidden="true" /></router-link>
    </section>
    <section class="panel">
      <h2>我的最近操作</h2>
      <p v-if="!dashboard.recentActions.length" class="empty">暂无操作记录</p>
      <div v-for="(item, index) in dashboard.recentActions" :key="index" class="row">
        <span>{{ actionNames[item.action] || '其他操作' }}</span>
        <span v-if="item.bizId != null" class="muted">{{ targetNames[item.bizType] || '记录' }} #{{ item.bizId }}</span>
        <time class="muted" :datetime="item.createdAt">{{ item.createdAt.replace('T', ' ').slice(0, 19) }}</time>
      </div>
    </section>
  </div>
</template>

<style scoped>
.overview { background: linear-gradient(115deg, #fff 48%, #e8f6f3); overflow-wrap: anywhere; }
.summary { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: 16px; margin: 24px 0 0; }
.summary div { border-left: 3px solid #91cfc4; padding-left: 14px; }
dt, time { color: var(--subtle); font-size: 14px; }
dd { margin: 4px 0 0; color: #12554e; font-size: 30px; font-weight: 650; font-variant-numeric: tabular-nums; }
.student dd { font-size: 18px; }
.modules { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 350px), 1fr)); gap: 20px; margin-top: 20px; }
.module { display: flex; align-items: center; gap: 14px; padding: 22px; color: var(--ink); }
.module:hover { border-color: var(--el-color-primary); text-decoration: none; }
.module-icon { width: 28px; color: var(--el-color-primary); flex-shrink: 0; }
.module h2 { margin: 0; }
.module .badge { margin-left: auto; white-space: nowrap; }
.module .waiting { background: #fff2d6; color: #824407; }
.arrow { width: 16px; flex-shrink: 0; }
.workspace { display: grid; grid-template-columns: 2fr 3fr; gap: 20px; margin-top: 20px; align-items: start; }
h2 { margin-bottom: 16px; }
.entry, .pending-link { display: flex; align-items: center; justify-content: space-between; padding: 13px 0; }
.entry + .entry { border-top: 1px solid var(--line); }
.entry svg { width: 16px; }
.pending-link { padding: 12px; background: #fff6e8; color: #84480a; border-radius: 10px; }
.pending-link strong { font-size: 21px; }
.row { flex-wrap: wrap; gap: 6px 12px; padding: 12px 0; }
time { margin-left: auto; }
@media (max-width: 800px) {
  .module { padding: 16px; gap: 10px; }
  .module .muted { font-size: 13px; }
  .workspace { grid-template-columns: 1fr; }
  .summary { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
</style>
