<script setup>
import { computed, onMounted, ref } from 'vue'
import { ArrowRight, Bell, Calendar, Compass, FolderOpened, Lock, OfficeBuilding, Reading, Refresh } from '@element-plus/icons-vue'
import { getDashboard, users } from '../api'
import { moduleRoutes } from '../modules'
import { schoolStatuses } from '../management'
import { activeGrant, canManageDirectory, canManageUsers, identity, useAction } from '../session'
import practiceBanner from '../assets/practice-banner.jpg'
import courseBanner from '../assets/course-banner.jpg'

const dashboard = ref(null)
const student = ref(null)
const { pending, error, run } = useAction()
const role = computed(() => activeGrant.value?.roleCode)
const greetingTitle = computed(() => {
  if (!identity.value || !activeGrant.value) return '工作台'
  if (identity.value.realName === activeGrant.value.roleName) {
    return `${activeGrant.value.orgName} · 管理工作台`
  }
  return `你好，${identity.value.realName}`
})
const subtitles = {
  PLATFORM_ADMIN: '统筹平台组织、账号安全与跨校业务督导',
  SCHOOL_ADMIN: '审批校内实践与课程，管理学院及学籍状态',
  COLLEGE_ADMIN: '统筹本院班级组织、人员名录与项目审批',
  TEACHER: '发布班级实践与课程任务，跟进学生签到与评分',
  STUDENT: '参与校园公益实践与在线课程，累计有效时长与成长证明',
}
const orgLinks = { PLATFORM_ADMIN: '管理学校', SCHOOL_ADMIN: '管理学院', COLLEGE_ADMIN: '管理班级' }
const actionNames = {
  PASSWORD_CHANGED: '更新登录密码', PASSWORD_RESET: '重置密码',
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
}
const targetNames = {
  USER: '账号', ORG: '组织', FILE: '附件', STUDENT_IMPORT: '导入批次', PROJECT: '项目',
  PARTICIPANT: '参与记录', COURSE: '课程', ENROLLMENT: '选课记录', ATTEMPT: '答卷',
}
const moduleArt = { practice: practiceBanner, course: courseBanner }
const moduleTags = { practice: '实践认证', course: '线上修读' }

// 两端同时启用才显示入口。公共页面不直接引用任何业务模块组件或接口。
const entries = computed(() => moduleRoutes
  .filter(route => dashboard.value?.modules.includes(route.meta.moduleId))
  .map(route => ({ route, summary: dashboard.value.summaries?.[route.meta.moduleId] })))

const totalPending = computed(() => entries.value.reduce((sum, item) => sum + Number(item.summary?.pending || 0), 0))
const totalHours = computed(() => {
  const sum = entries.value.reduce((acc, item) => acc + Number(item.summary?.validHours || 0), 0)
  return Number(sum.toFixed(2))
})
const totalCertificates = computed(() => entries.value.reduce((sum, item) => sum + Number(item.summary?.certificates || 0), 0))
const activeRatio = computed(() => {
  if (!dashboard.value || !dashboard.value.userCount) return 0
  return Math.min(100, Math.round((dashboard.value.activeCount / dashboard.value.userCount) * 100))
})

const actionCue = computed(() => {
  if (!dashboard.value) return null
  if (totalPending.value > 0) {
    return {
      tone: 'coral',
      text: `当前有 ${totalPending.value} 项待跟进任务，点击下方模块卡片即可处理。`,
      to: entries.value.find(e => e.summary?.pending > 0)?.route.path,
      cta: '去处理',
    }
  }
  if (canManageDirectory.value && dashboard.value.pendingPasswordCount > 0) {
    return {
      tone: 'coral',
      text: `辖区内有 ${dashboard.value.pendingPasswordCount} 位成员尚未完成首次改密。`,
      to: canManageUsers.value ? '/users' : '/directory',
      cta: canManageUsers.value ? '查看账号' : '查看人员',
    }
  }
  if (role.value === 'STUDENT') {
    if (totalHours.value > 0 || totalCertificates.value > 0) {
      return {
        tone: 'teal',
        text: `已累计认证 ${totalHours.value} 小时、取得 ${totalCertificates.value} 份证明，继续参加新项目或课程吧。`,
        to: entries.value[0]?.route.path,
        cta: '逛逛活动',
      }
    }
    return {
      tone: 'teal',
      text: '暂无待办，快去挑选开放中的公益实践或在线课程开启你的第一份成长记录。',
    }
  }
  return {
    tone: 'teal',
    text: '当前暂无积压审批，可点击下方模块发起新项目、维护课程或查看班级进展。',
  }
})

function moduleCopy(moduleId, summary) {
  if (role.value === 'STUDENT') {
    if (summary && (Number(summary.validHours || 0) > 0 || Number(summary.certificates || 0) > 0)) {
      return `本方向已获得 ${summary.validHours} 小时 · ${summary.certificates} 份证明`
    }
    return moduleId === 'practice'
      ? '报名校内志愿项目、签到并提交成果即可累计时长'
      : '选修课程、完成学习时长与结课考核即可获证'
  }
  if (summary?.pending > 0) {
    return moduleId === 'practice'
      ? `有 ${summary.pending} 项实践审批或成果评阅等待处理`
      : `有 ${summary.pending} 项课程审批或试卷评阅等待处理`
  }
  return moduleId === 'practice'
    ? '管理班级实践项目，跟进报名、签到与成果审核'
    : '维护章节课时与固定试卷，查看选课学习与成绩'
}

function isWarmAction(action) {
  return action?.includes('SUBMITTED') || action?.includes('REJECTED') || action?.includes('PASSED') || action?.includes('AWARDED')
}

function formatTarget(item) {
  if (item.bizId == null || (item.bizType === 'USER' && item.bizId === identity.value?.id)) return ''
  if (item.bizType === 'USER') return '成员账号'
  return `${targetNames[item.bizType] || '记录'} #${item.bizId}`
}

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
    <div class="heading overview-head">
      <div>
        <span v-if="role !== 'STUDENT'" class="role-pill">{{ activeGrant.roleName }} · {{ activeGrant.orgName }}</span>
        <h1>{{ greetingTitle }}</h1>
        <p class="muted">{{ subtitles[role] }}</p>
        <p v-if="role === 'STUDENT' && student" class="student-strip">
          <span>{{ student.orgName }}</span>
          <span>·</span>
          <span>学号 <strong>{{ student.studentNo || '未登记' }}</strong></span>
          <span>·</span>
          <span class="status-tag">{{ schoolStatuses[student.schoolStatus] || '未登记' }}</span>
        </p>
      </div>
      <el-button :icon="Refresh" :loading="pending" class="refresh-btn" aria-label="刷新工作台" @click="load">
        <span class="refresh-label">刷新</span>
      </el-button>
    </div>

    <div v-if="actionCue" class="action-cue" :class="actionCue.tone">
      <Bell class="cue-icon" aria-hidden="true" />
      <span>{{ actionCue.text }}</span>
      <router-link v-if="actionCue.to" :to="actionCue.to" class="cue-link">
        {{ actionCue.cta }}<ArrowRight aria-hidden="true" />
      </router-link>
    </div>

    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-else-if="!dashboard" class="empty" role="status">正在加载工作台…</p>
    <template v-if="dashboard">
      <dl v-if="role === 'STUDENT'" class="summary student-kpi">
        <div class="metric-card">
          <dt>有效时长</dt>
          <dd>{{ totalHours }} <small>小时</small></dd>
        </div>
        <div class="metric-card">
          <dt>获得证明</dt>
          <dd>{{ totalCertificates }} <small>份</small></dd>
        </div>
        <div class="metric-card" :class="{ hot: totalPending > 0 }">
          <dt>待办任务</dt>
          <dd>{{ totalPending }} <small>项</small></dd>
        </div>
      </dl>
      <dl v-else class="summary">
        <div v-if="canManageDirectory" class="metric-card"><dt>组织数</dt><dd>{{ dashboard.orgCount }}</dd></div>
        <div class="metric-card"><dt>{{ role === 'TEACHER' ? '班级成员' : '人员总数' }}</dt><dd>{{ dashboard.userCount }}</dd></div>
        <div class="metric-card"><dt>学生人数</dt><dd>{{ dashboard.studentCount }}</dd></div>
        <div class="metric-card">
          <dt>账号启用率（{{ dashboard.activeCount }}/{{ dashboard.userCount }}）</dt>
          <dd>{{ activeRatio }}<small>%</small></dd>
          <div class="ratio-bar" aria-hidden="true">
            <span class="ratio-fill" :style="{ width: `${activeRatio}%` }" />
          </div>
        </div>
      </dl>
    </template>
  </section>

  <!-- 只显示当前授权下已经启用的模块。两个方向分别统计，避免把撤回的课程时长计入档案。 -->
  <section v-if="entries.length" class="modules" aria-label="业务待办">
    <router-link v-for="{ route, summary } in entries" :key="route.path" class="module-card" :to="route.path">
      <div class="module-body">
        <div class="module-top">
          <span class="module-chip">
            <component :is="route.meta.moduleId === 'practice' ? Calendar : Reading" aria-hidden="true" />
            {{ moduleTags[route.meta.moduleId] }}
          </span>
          <span v-if="summary" class="badge" :class="{ waiting: summary.pending > 0 }">
            {{ summary.pending ? `${summary.pending} 项待办` : '暂无待办' }}
          </span>
        </div>
        <h2>{{ route.meta.title }}</h2>
        <p class="module-stats">{{ moduleCopy(route.meta.moduleId, summary) }}</p>
        <span class="enter-pill" :class="{ hot: summary?.pending > 0 }">
          {{ summary?.pending > 0 ? '立即处理' : `进入${route.meta.title}` }}
          <ArrowRight aria-hidden="true" />
        </span>
      </div>
      <div class="module-art" aria-hidden="true">
        <img :src="moduleArt[route.meta.moduleId]" alt="" loading="lazy" />
      </div>
    </router-link>
  </section>

  <div v-if="dashboard" class="workspace">
    <section class="panel">
      <h2>快捷入口</h2>
      <router-link v-if="canManageDirectory" class="entry" to="/orgs">
        <span class="entry-left"><OfficeBuilding class="entry-icon" aria-hidden="true" />{{ orgLinks[role] }}</span>
        <ArrowRight class="entry-arrow" aria-hidden="true" />
      </router-link>
      <router-link v-if="role !== 'STUDENT'" class="entry" to="/directory">
        <span class="entry-left"><Compass class="entry-icon" aria-hidden="true" />{{ canManageDirectory ? '人员管理与学生导入' : '查看班级名录' }}</span>
        <ArrowRight class="entry-arrow" aria-hidden="true" />
      </router-link>
      <router-link class="entry" to="/profile">
        <span class="entry-left"><FolderOpened class="entry-icon" aria-hidden="true" />我的身份与附件</span>
        <ArrowRight class="entry-arrow" aria-hidden="true" />
      </router-link>
      <router-link class="entry" to="/password">
        <span class="entry-left"><Lock class="entry-icon" aria-hidden="true" />修改登录密码</span>
        <ArrowRight class="entry-arrow" aria-hidden="true" />
      </router-link>
    </section>
    <section class="panel">
      <h2>最近操作</h2>
      <p v-if="!dashboard.recentActions.length" class="empty">暂无操作记录</p>
      <div v-for="(item, index) in dashboard.recentActions" :key="index" class="row action-row">
        <span class="timeline-dot" :class="{ warm: isWarmAction(item.action) }" aria-hidden="true" />
        <span class="action-title">{{ actionNames[item.action] || '其他操作' }}</span>
        <span v-if="formatTarget(item)" class="muted">{{ formatTarget(item) }}</span>
        <time class="muted" :datetime="item.createdAt">{{ item.createdAt.replace('T', ' ').slice(0, 19) }}</time>
      </div>
    </section>
  </div>
</template>

<style scoped>
.overview {
  background: #ffffff;
  overflow-wrap: anywhere;
}
.overview-head { align-items: flex-start; flex-wrap: nowrap; }
.role-pill {
  display: inline-flex;
  align-items: center;
  padding: 4px 11px;
  border-radius: 999px;
  background: var(--sage-soft);
  color: var(--el-color-primary);
  font-size: 12.5px;
  font-weight: 650;
  margin-bottom: 8px;
}
.student-strip {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 8px;
  margin-top: 8px;
  font-size: 13.5px;
  color: var(--subtle);
}
.student-strip strong { color: var(--ink); font-weight: 600; }
.status-tag {
  padding: 1px 8px;
  border-radius: 999px;
  background: #e3f4eb;
  color: #0b6940;
  font-size: 12px;
  font-weight: 600;
}
.refresh-btn { border-radius: 10px; flex-shrink: 0; }

.action-cue {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 14px;
  padding: 11px 15px;
  border-radius: 14px;
  font-size: 14px;
  font-weight: 550;
  flex-wrap: wrap;
}
.action-cue.coral {
  background: var(--accent-soft);
  color: var(--accent-ink);
  border: 1px solid var(--accent-border);
}
.action-cue.teal {
  background: var(--sage-soft);
  color: #165446;
  border: 1px solid var(--sage-border);
}
.cue-icon { width: 17px; flex-shrink: 0; }
.cue-link {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-weight: 650;
  color: inherit;
  padding: 4px 12px;
  border-radius: 999px;
  background: #ffffff;
  box-shadow: 0 1px 4px #123e3514;
}
.cue-link svg { width: 14px; }
.cue-link:hover { text-decoration: none; }

.summary {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(152px, 1fr));
  gap: 12px;
  margin: 14px 0 0;
}
.metric-card {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  padding: 12px 15px;
  border-radius: 14px;
  background: #f7faf8;
  border: 1px solid #e1ebe6;
  min-width: 0;
}
.metric-card.hot {
  background: var(--accent-soft);
  border-color: var(--accent-border);
}
.metric-card.hot dd { color: var(--accent-deep); }
dt, time { color: var(--subtle); font-size: 13px; }
dd {
  margin: 4px 0 0;
  color: #144d41;
  font-size: 25px;
  font-weight: 700;
  line-height: 1.2;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
dd small { font-size: 13px; font-weight: 550; color: var(--subtle); }
.ratio-bar {
  margin-top: 8px;
  height: 5px;
  border-radius: 999px;
  background: #dce8e2;
  overflow: hidden;
}
.ratio-fill {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: var(--el-color-primary);
}

.modules {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 440px), 1fr));
  gap: 18px;
  margin-top: 18px;
}
.module-card {
  display: grid;
  grid-template-columns: minmax(0, 1.2fr) 196px;
  min-height: 182px;
  border-radius: 22px;
  border: 1px solid var(--line);
  background: #ffffff;
  color: var(--ink);
  overflow: hidden;
  box-shadow: 0 10px 28px -18px #123e3528;
  transition: transform .18s ease, border-color .18s ease, box-shadow .18s ease;
}
.module-card:hover {
  transform: translateY(-2px);
  border-color: var(--el-color-primary);
  box-shadow: 0 16px 34px -18px #123e353d;
  text-decoration: none;
}
.module-body {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  padding: 20px 10px 20px 22px;
  background: #ffffff;
  min-width: 0;
}
.module-top {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.module-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 3px 10px;
  border-radius: 999px;
  background: var(--sage-soft);
  color: var(--el-color-primary);
  font-size: 12px;
  font-weight: 650;
}
.module-chip svg { width: 13px; }
.module-top .badge.waiting {
  background: var(--accent-soft);
  color: var(--accent-ink);
  border: 1px solid var(--accent-border);
}
.module-body h2 { margin: 11px 0 4px; font-size: 21px; color: var(--ink); }
.module-stats { color: var(--subtle); font-size: 13.5px; line-height: 1.45; }
.enter-pill {
  margin-top: auto;
  padding: 7px 15px;
  border-radius: 999px;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 13px;
  font-weight: 650;
  background: var(--el-color-primary);
  color: #ffffff;
  transition: background-color .16s ease;
}
.enter-pill svg { width: 14px; }
.enter-pill.hot { background: var(--accent); }
.module-card:hover .enter-pill:not(.hot) { background: #145345; }
.module-card:hover .enter-pill.hot { background: var(--accent-deep); }
.module-art {
  background: #ffffff;
  padding: 12px 14px 12px 0;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
}
.module-art img {
  width: 100%;
  height: 100%;
  max-height: 158px;
  object-fit: contain;
  display: block;
}

.workspace { display: grid; grid-template-columns: 2fr 3fr; gap: 18px; margin-top: 18px; align-items: start; }
h2 { margin-bottom: 14px; }
.entry { display: flex; align-items: center; justify-content: space-between; padding: 13px 0; color: var(--ink); font-weight: 550; }
.entry:hover { color: var(--el-color-primary); text-decoration: none; }
.entry + .entry { border-top: 1px solid var(--line); }
.entry-left { display: inline-flex; align-items: center; gap: 10px; }
.entry-icon { width: 18px; color: var(--el-color-primary); }
.entry-arrow { width: 16px; color: var(--subtle); }
.action-row { flex-wrap: wrap; gap: 8px 12px; padding: 12px 0; }
.timeline-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--el-color-primary);
  flex-shrink: 0;
}
.timeline-dot.warm { background: var(--accent); }
.action-title { font-weight: 550; }
time { margin-left: auto; }

@media (max-width: 800px) {
  .workspace { grid-template-columns: 1fr; }
  .summary { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .student-kpi { grid-template-columns: repeat(3, minmax(0, 1fr)); }
  .module-card { grid-template-columns: minmax(0, 1fr) 138px; min-height: 156px; }
  .module-body { padding: 16px 8px 16px 16px; }
  .module-body h2 { font-size: 19px; }
}
@media (max-width: 520px) {
  .refresh-label { display: none; }
  .refresh-btn { padding: 8px; }
  .student-kpi { gap: 8px; }
  .student-kpi .metric-card { padding: 10px 10px; }
  .student-kpi dt { font-size: 12px; white-space: nowrap; }
  .student-kpi dd { font-size: 20px; }
  .module-card { grid-template-columns: minmax(0, 1fr) 104px; min-height: 132px; }
  .module-body { padding: 14px 4px 14px 14px; }
  .module-stats { display: none; }
  .enter-pill { margin-top: 10px; padding: 5px 12px; font-size: 12.5px; }
  .module-art { padding: 8px 10px 8px 0; }
  .module-art img { max-height: 108px; }
}
</style>
