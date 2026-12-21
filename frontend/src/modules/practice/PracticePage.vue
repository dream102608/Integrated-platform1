<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { activeGrant, canManageDirectory, identity, useAction } from '../../core/session'
import { practice } from '../../core/api'
import ModuleBoard from '../../core/components/ModuleBoard.vue'
import ReviewButtons from '../../core/components/ReviewButtons.vue'
import AwardProof from '../../core/components/AwardProof.vue'
import PracticeImports from './PracticeImports.vue'

const route = useRoute()
const { run, pending, error } = useAction()
const student = computed(() => activeGrant.value?.roleCode === 'STUDENT')
const canReview = computed(() => canManageDirectory.value)

const states = { SIGNED: '已报名', CHECKED: '已签到', SUBMITTED: '成果待审', REJECTED: '需重交', PASSED: '已通过' }
const outcomeStates = { PENDING: '待审核', APPROVED: '已通过', REJECTED: '已驳回', ARCHIVED: '已归档' }
const outcomeCategories = [
  { value: 'REPORT', label: '总结报告' }, { value: 'RESEARCH', label: '调研报告' },
  { value: 'MEDIA', label: '影像资料' }, { value: 'NEWS', label: '新闻宣传' }, { value: 'OTHER', label: '其他' },
]
const fileTypes = ['PNG', 'JPEG', 'PDF', 'DOCX', 'XLSX']
const categoryName = value => outcomeCategories.find(item => item.value === value)?.label || value

const records = item => item.participants
const date = value => value?.replace('T', ' ').slice(0, 16)
const draft = item => ({
  startsAt: item?.startsAt?.slice(0, 16), endsAt: item?.endsAt?.slice(0, 16),
  scopeOrgId: item?.scopeOrgId ?? item?.classId ?? null, mode: item?.mode ?? 'OFFLINE',
  leaderId: item?.leaderId ?? identity.value?.id, requirement: item?.requirement ?? '',
  allowedTypes: item?.allowedTypes ? item.allowedTypes.split(',') : [],
  issueCertificate: item?.issueCertificate ?? true,
  unitIds: item?.units?.map(unit => unit.orgId) ?? [],
})
const content = ref({})
const attachments = ref({})
const leaders = ref([])
const projectFiles = ref([])
const projectFileInput = ref(null)
const qr = ref(null)
const recordForm = ref({ title: '', content: '', recordedAt: '', files: [] })
const outcomeForm = ref({ title: '', category: 'REPORT', summary: '', files: [] })
const checkinCode = ref(route.query.checkinCode ? String(route.query.checkinCode) : '')
const codeDone = ref(false)

onMounted(async () => {
  if (!student.value) {
    try { leaders.value = await practice.leaders() } catch { leaders.value = [] }
  }
})

function summary(item, isStudent) {
  if (isStudent) return states[item.participants[0]?.status] || '未报名'
  return `${item.participants.length} 人报名 · ${item.participants.filter(p => p.status === 'SUBMITTED').length} 待审`
}

function archive(act) {
  if (window.confirm('归档后不能再报名、签到或重交成果。确定归档？')) act('archive')
}

async function submitResult(row, act) {
  const data = new FormData()
  data.append('content', content.value[row.id] || '')
  for (const file of attachments.value[row.id] || []) data.append('attachments', file)
  if (await act('submissions', data)) {
    content.value[row.id] = ''
    attachments.value[row.id] = []
  }
}

function checkinWithCode() {
  run(async () => {
    if (!checkinCode.value.trim()) return ElMessage.info('请输入签到码')
    await practice.checkinByCode(checkinCode.value.trim())
    ElMessage.success('签到成功')
    codeDone.value = true
    window.location.assign('/practice')
  })
}

function cancelProject(item, act) {
  const reason = window.prompt('请输入取消项目的原因')
  if (reason == null) return
  if (!reason.trim()) return ElMessage.warning('请填写取消原因')
  act('cancel', { reason: reason.trim() })
}

function terminateProject(item, act) {
  const reason = window.prompt('请输入终止项目的原因')
  if (reason == null) return
  if (!reason.trim()) return ElMessage.warning('请填写终止原因')
  act('terminate', { reason: reason.trim() })
}

function loadQr(item, reload) {
  run(async () => {
    const code = await practice.checkinCode(item.id)
    qr.value = { projectId: item.id, code: code.code, expiresAt: code.expiresAt, url: code.url, stamp: Date.now() }
  })
}

function uploadProjectFiles(item, reload) {
  run(async () => {
    if (!projectFiles.value.length) return ElMessage.info('请先选择项目附件')
    await practice.uploadProjectFiles(item.id, projectFiles.value)
    ElMessage.success('项目附件已上传')
    projectFiles.value = []
    if (projectFileInput.value) projectFileInput.value.value = ''
    await reload()
  })
}

function addRecord(item, reload) {
  run(async () => {
    if (!recordForm.value.title.trim() || !recordForm.value.content.trim()) {
      return ElMessage.info('请填写记录标题和内容')
    }
    await practice.addRecord(item.id, recordForm.value)
    ElMessage.success('过程记录已保存')
    recordForm.value = { title: '', content: '', recordedAt: '', files: [] }
    await reload()
  })
}

function submitOutcome(item, reload) {
  run(async () => {
    if (!outcomeForm.value.title.trim() || !outcomeForm.value.summary.trim()) {
      return ElMessage.info('请填写成果名称和简介')
    }
    await practice.addOutcome(item.id, outcomeForm.value)
    ElMessage.success('正式成果已提交，等待审核')
    outcomeForm.value = { title: '', category: 'REPORT', summary: '', files: [] }
    await reload()
  })
}

function reviewOutcome(item, outcome, decision, reload) {
  run(async () => {
    await practice.reviewOutcome(item.id, outcome.id, decision)
    ElMessage.success('操作成功')
    await reload()
  })
}

function archiveOutcome(item, outcome, reload) {
  run(async () => {
    await practice.archiveOutcome(item.id, outcome.id)
    ElMessage.success('成果已归档并进入成果展示中心')
    await reload()
  })
}
</script>

<template>
  <section v-if="checkinCode && !codeDone" class="panel">
    <h2>扫码签到</h2>
    <p class="muted">签到码：<strong>{{ checkinCode }}</strong>（请确认已报名且已登录学生账号）</p>
    <div class="module-buttons">
      <el-button type="primary" :loading="pending" @click="checkinWithCode">确认签到</el-button>
    </div>
    <p v-if="error" role="alert" class="error">{{ error }}</p>
  </section>
  <section v-if="!student && canReview" class="panel module-buttons">
    <router-link to="/practice-outcomes">进入公益实践成果展示中心</router-link>
  </section>
  <PracticeImports v-if="student || canManageDirectory" />
  <ModuleBoard title="公益实践" noun="项目" endpoint="/practice/projects" :draft="draft" :records="records" :summary="summary">
    <template #fields="{ form, scopeOrgs }">
      <div class="module-fields">
        <label>参与范围
          <select v-model.number="form.scopeOrgId" class="field" required>
            <option v-for="org in scopeOrgs" :key="org.id" :value="org.id">
              {{ { PLATFORM: '平台', SCHOOL: '学校', COLLEGE: '学院', CLASS: '班级' }[org.type] }} · {{ org.name }}
            </option>
          </select>
        </label>
        <label>项目类型
          <select v-model="form.mode" class="field" required>
            <option value="OFFLINE">线下实践（活动期间签到后提交成果）</option>
            <option value="ONLINE">线上实践（报名后直接提交成果，无需签到）</option>
          </select>
        </label>
        <label>项目负责人
          <select v-model.number="form.leaderId" class="field" required>
            <option v-for="leader in leaders" :key="leader.id" :value="leader.id">
              {{ leader.realName }}（{{ leader.orgName }}）
            </option>
            <option v-if="form.leaderId && !leaders.some(leader => leader.id === form.leaderId)"
              :value="form.leaderId">{{ identity?.realName }}（我）</option>
          </select>
        </label>
        <label>开始时间<input v-model="form.startsAt" class="field" type="datetime-local" required /></label>
        <label>结束时间<input v-model="form.endsAt" class="field" type="datetime-local" :min="form.startsAt" required /></label>
      </div>
      <label>额外参与单位（可多选；每个单位包含其下级组织，主范围继续生效）
        <select v-model="form.unitIds" class="field" multiple size="4">
          <option v-for="org in scopeOrgs" :key="org.id" :value="org.id">
            {{ { PLATFORM: '平台', SCHOOL: '学校', COLLEGE: '学院', CLASS: '班级' }[org.type] }} · {{ org.name }}
          </option>
        </select>
      </label>
      <label>完成要求（可选）
        <textarea class="field" v-model.trim="form.requirement" maxlength="1000"
          placeholder="说明需提交的成果、格式或数量要求" />
      </label>
      <div class="module-fields">
        <div>
          <span class="muted">允许提交的材料类型（不选则不限）</span>
          <div class="module-buttons">
            <label v-for="type in fileTypes" :key="type" class="check-inline">
              <input type="checkbox" :value="type" v-model="form.allowedTypes" /> {{ type }}
            </label>
          </div>
        </div>
        <label class="check-inline">
          <input type="checkbox" v-model="form.issueCertificate" /> 审核通过后发放证书
        </label>
      </div>
      <p class="muted">本班在校学生可在活动结束前报名；线下项目在活动期间签到，教师可在归档前补签；线上项目报名后直接提交成果。</p>
    </template>

    <template #default="{ item, student: isStudent, owner, pending: boardPending, act, scopeOrgs, reload }">
      <p class="muted">活动时间：{{ date(item.startsAt) }} 至 {{ date(item.endsAt) }} ·
        项目类型：{{ item.mode === 'ONLINE' ? '线上实践（无需签到）' : '线下实践（需签到）' }} ·
        负责人：{{ item.leaderName || '—' }} · {{ item.issueCertificate ? '发放证书' : '不发放证书' }}</p>
      <p v-if="item.requirement" class="module-copy">完成要求：{{ item.requirement }}</p>
      <p v-if="item.allowedTypes" class="muted">允许提交材料：{{ item.allowedTypes }}</p>
      <p v-if="item.units?.length" class="muted">额外参与单位：{{ item.units.map(unit => unit.orgName).join('、') }}</p>
      <div v-if="item.status === 'PUBLISHED'" class="module-buttons">
        <el-button v-if="isStudent && !owner && !item.participants.length" type="primary" :disabled="boardPending"
          @click="act('signup')">我要报名</el-button>
        <el-button v-if="!isStudent && scopeOrgs.some(org => org.id === item.scopeOrgId)"
          :disabled="boardPending" @click="archive(act)">归档项目</el-button>
        <span v-if="isStudent && owner" class="notice">创建人不能参加本项目。</span>
      </div>
      <div v-if="!isStudent && (owner || canReview) && !['CANCELLED', 'TERMINATED'].includes(item.status)" class="module-buttons">
        <el-button v-if="item.mode !== 'ONLINE' && item.status === 'PUBLISHED'" :disabled="pending || boardPending"
          @click="loadQr(item, reload)">生成签到二维码</el-button>
        <el-button v-if="['DRAFT', 'PENDING', 'REJECTED', 'PUBLISHED'].includes(item.status)" :disabled="pending || boardPending"
          @click="cancelProject(item, act)">取消项目</el-button>
        <el-button v-if="item.status === 'PUBLISHED'" :disabled="pending || boardPending"
          @click="terminateProject(item, act)">终止项目</el-button>
      </div>
      <div v-if="qr && qr.projectId === item.id" class="module-block">
        <h3>活动签到二维码</h3>
        <img :src="`/api/practice/projects/${item.id}/qrcode?t=${qr.stamp}`" alt="活动签到二维码"
          style="width: 220px; height: 220px" />
        <p>签到码：<strong>{{ qr.code }}</strong> · 有效期至 {{ date(qr.expiresAt) }}</p>
        <p class="muted">学生登录后可扫码，或打开链接：{{ qr.url }}</p>
      </div>
      <div v-if="item.attachments?.length" class="module-block">
        <h3>项目附件</h3>
        <ul class="submission-files">
          <li v-for="file in item.attachments" :key="file.id">
            <a :href="`/api/files/${file.id}/download`">{{ file.originalName }}</a>
            <span class="muted">（{{ Math.ceil(file.fileSize / 1024) }} KB）</span>
          </li>
        </ul>
      </div>
      <div v-if="!isStudent && (owner || canReview) && !['CANCELLED', 'TERMINATED'].includes(item.status)" class="module-buttons">
        <input ref="projectFileInput" type="file" multiple accept=".png,.jpg,.jpeg,.pdf,.docx,.xlsx"
          @change="projectFiles = Array.from($event.target.files || [])" />
        <el-button :disabled="pending || boardPending" @click="uploadProjectFiles(item, reload)">上传项目附件</el-button>
      </div>
      <h2 v-if="item.participants.length">{{ isStudent ? '我的参与记录' : '报名与成果审核' }}</h2>
      <section v-for="row in item.participants" :key="row.id" class="module-block">
        <div class="heading">
          <strong>{{ row.studentName }}</strong>
          <span class="badge">{{ states[row.status] }}</span>
        </div>
        <p class="muted">报名 {{ date(row.createdAt) }}
          <span v-if="row.checkedAt"> · 签到 {{ date(row.checkedAt) }}</span>
          <span v-if="row.submittedAt"> · 提交 {{ date(row.submittedAt) }}</span>
          <span v-if="row.reviewedAt"> · 审核 {{ date(row.reviewedAt) }}</span>
        </p>
        <p v-if="row.content" class="module-copy">{{ row.content }}</p>
        <ul v-if="row.attachments?.length" class="submission-files" aria-label="成果附件">
          <li v-for="file in row.attachments" :key="file.id">
            <a :href="`/api/files/${file.id}/download`">{{ file.originalName }}</a>
            <span class="muted">（{{ Math.ceil(file.fileSize / 1024) }} KB）</span>
          </li>
        </ul>
        <p v-if="row.reason" class="notice">请修改后重新提交：{{ row.reason }}</p>
        <AwardProof :record="row" :title="item.title" kind="公益实践" />
        <p v-if="row.awardedHours && !row.certificateNo" class="notice">已登记 {{ row.awardedHours }} 小时（本项目不发放证书）。</p>
        <template v-if="item.status === 'PUBLISHED'">
          <el-button v-if="item.mode !== 'ONLINE' && row.status === 'SIGNED' && (isStudent || row.studentId !== identity.id)"
            type="primary" :disabled="boardPending"
            @click="act(isStudent ? 'checkin' : `participants/${row.studentId}/checkin`)">
            {{ isStudent ? '现场签到' : '补录签到' }}
          </el-button>
          <form v-if="isStudent && (item.mode === 'ONLINE' ? ['SIGNED', 'REJECTED'] : ['CHECKED', 'REJECTED']).includes(row.status)"
            @submit.prevent="submitResult(row, act)">
            <label>实践成果
              <textarea class="field" v-model.trim="content[row.id]" maxlength="5000" required
                placeholder="记录服务内容和收获，可补充成果链接" />
            </label>
            <label>成果附件（最多 5 个，PNG/JPEG/PDF/DOCX/XLSX，单个不超过 10 MB）
              <input class="field" type="file" multiple accept=".png,.jpg,.jpeg,.pdf,.docx,.xlsx"
                :disabled="boardPending" @change="attachments[row.id] = Array.from($event.target.files || [])" />
            </label>
            <el-button native-type="submit" type="primary" :disabled="boardPending">提交成果</el-button>
          </form>
          <ReviewButtons v-if="!isStudent && row.studentId !== identity.id && row.status === 'SUBMITTED'"
            :pending="boardPending" @decide="act(`participants/${row.studentId}/review`, $event)" />
        </template>
      </section>

      <div v-if="item.outcomes?.length || (!isStudent && (owner || canReview) && ['PUBLISHED', 'ARCHIVED'].includes(item.status))"
        class="module-block">
        <h2>正式成果</h2>
        <p v-if="!item.outcomes?.length" class="empty">暂无正式成果。</p>
        <section v-for="outcome in item.outcomes" :key="outcome.id" class="module-block">
          <div class="heading">
            <strong>{{ outcome.title }}</strong>
            <span class="badge">{{ outcomeStates[outcome.status] }}</span>
          </div>
          <p class="muted">{{ categoryName(outcome.category) }} · 提交人 {{ outcome.submitterName }} · {{ date(outcome.createdAt) }}
            <span v-if="outcome.reviewedAt"> · 审核 {{ date(outcome.reviewedAt) }}</span>
            <span v-if="outcome.archivedAt"> · 归档 {{ date(outcome.archivedAt) }}</span>
          </p>
          <p class="module-copy">{{ outcome.summary }}</p>
          <ul v-if="outcome.attachments?.length" class="submission-files" aria-label="正式成果附件">
            <li v-for="file in outcome.attachments" :key="file.id">
              <a :href="`/api/files/${file.id}/download`">{{ file.originalName }}</a>
              <span class="muted">（{{ Math.ceil(file.fileSize / 1024) }} KB）</span>
            </li>
          </ul>
          <p v-if="outcome.reason" class="notice">审核意见：{{ outcome.reason }}</p>
          <div v-if="!isStudent && canReview && outcome.status === 'PENDING' && outcome.submitterId !== identity.id"
            class="module-buttons">
            <ReviewButtons :pending="pending || boardPending" @decide="reviewOutcome(item, outcome, $event, reload)" />
          </div>
          <div v-if="!isStudent && canReview && outcome.status === 'APPROVED'" class="module-buttons">
            <el-button type="primary" :disabled="pending || boardPending"
              @click="archiveOutcome(item, outcome, reload)">归档成果</el-button>
          </div>
        </section>
        <div v-if="!isStudent && (owner || canReview) && ['PUBLISHED', 'ARCHIVED'].includes(item.status)">
          <h3>提交正式成果</h3>
          <div class="module-fields">
            <label>成果名称<input class="field" v-model.trim="outcomeForm.title" maxlength="120" /></label>
            <label>成果类别
              <select class="field" v-model="outcomeForm.category">
                <option v-for="option in outcomeCategories" :key="option.value" :value="option.value">{{ option.label }}</option>
              </select>
            </label>
          </div>
          <label>成果简介<textarea class="field" v-model.trim="outcomeForm.summary" maxlength="1000" /></label>
          <label>成果附件（最多 5 个，PNG/JPEG/PDF/DOCX/XLSX）
            <input type="file" multiple accept=".png,.jpg,.jpeg,.pdf,.docx,.xlsx"
              @change="outcomeForm.files = Array.from($event.target.files || [])" />
          </label>
          <div class="module-buttons">
            <el-button type="primary" :disabled="pending || boardPending" @click="submitOutcome(item, reload)">提交正式成果</el-button>
          </div>
        </div>
      </div>

      <div v-if="item.records?.length || (!isStudent && (owner || canReview) && !['ARCHIVED', 'CANCELLED', 'TERMINATED'].includes(item.status))"
        class="module-block">
        <h2>项目实施过程记录</h2>
        <p v-if="!item.records?.length" class="empty">暂无过程记录。</p>
        <section v-for="record in item.records" :key="record.id" class="module-block">
          <div class="heading">
            <strong>{{ record.title }}</strong>
            <span class="muted">{{ date(record.recordedAt) }} · {{ record.authorName }}</span>
          </div>
          <p class="module-copy">{{ record.content }}</p>
          <ul v-if="record.attachments?.length" class="submission-files" aria-label="过程记录附件">
            <li v-for="file in record.attachments" :key="file.id">
              <a :href="`/api/files/${file.id}/download`">{{ file.originalName }}</a>
              <span class="muted">（{{ Math.ceil(file.fileSize / 1024) }} KB）</span>
            </li>
          </ul>
        </section>
        <div v-if="!isStudent && (owner || canReview) && !['ARCHIVED', 'CANCELLED', 'TERMINATED'].includes(item.status)">
          <h3>添加过程记录</h3>
          <div class="module-fields">
            <label>记录标题<input class="field" v-model.trim="recordForm.title" maxlength="120" /></label>
            <label>记录时间<input class="field" type="datetime-local" v-model="recordForm.recordedAt" /></label>
          </div>
          <label>记录内容<textarea class="field" v-model.trim="recordForm.content" maxlength="5000" /></label>
          <label>记录附件（最多 5 个，PNG/JPEG/PDF/DOCX/XLSX）
            <input type="file" multiple accept=".png,.jpg,.jpeg,.pdf,.docx,.xlsx"
              @change="recordForm.files = Array.from($event.target.files || [])" />
          </label>
          <div class="module-buttons">
            <el-button type="primary" :disabled="pending || boardPending" @click="addRecord(item, reload)">保存过程记录</el-button>
          </div>
        </div>
      </div>

      <div v-if="item.timeline?.length" class="module-block">
        <h2>项目状态时间线</h2>
        <ul class="timeline">
          <li v-for="entry in item.timeline" :key="entry.id">
            <strong>{{ entry.action }}</strong>
            <span class="muted"> · {{ date(entry.createdAt) }} · {{ entry.actorName || '系统' }}</span>
            <span v-if="entry.detail">：{{ entry.detail }}</span>
          </li>
        </ul>
      </div>
      <p v-if="error" role="alert" class="error">{{ error }}</p>
    </template>
  </ModuleBoard>
</template>

<style scoped>
.check-inline { display: inline-flex; align-items: center; gap: 6px; margin-right: 12px; }
.timeline { margin: 8px 0; padding-left: 20px; }
.timeline li { margin: 6px 0; }
</style>