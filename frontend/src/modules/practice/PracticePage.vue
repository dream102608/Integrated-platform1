<script setup>
import { ref } from 'vue'
import { identity } from '../../core/session'
import ModuleBoard from '../../core/components/ModuleBoard.vue'
import ReviewButtons from '../../core/components/ReviewButtons.vue'
import AwardProof from '../../core/components/AwardProof.vue'
import PracticeImports from './PracticeImports.vue'
import { activeGrant, canManageDirectory } from '../../core/session'

const states = { SIGNED: '已报名', CHECKED: '已签到', SUBMITTED: '成果待审', REJECTED: '需重交', PASSED: '已通过' }
const records = item => item.participants
const date = value => value?.replace('T', ' ').slice(0, 16)
const draft = item => ({ startsAt: item?.startsAt?.slice(0, 16), endsAt: item?.endsAt?.slice(0, 16),
  scopeOrgId: item?.scopeOrgId ?? item?.classId ?? null, mode: item?.mode ?? 'OFFLINE' })
const content = ref({})
const attachments = ref({})

function summary(item, student) {
  if (student) return states[item.participants[0]?.status] || '未报名'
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
</script>

<template>
  <PracticeImports v-if="activeGrant?.roleCode === 'STUDENT' || canManageDirectory" />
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
        <label>开始时间<input v-model="form.startsAt" class="field" type="datetime-local" required /></label>
        <label>结束时间<input v-model="form.endsAt" class="field" type="datetime-local" :min="form.startsAt" required /></label>
      </div>
      <p class="muted">本班在校学生可在活动结束前报名；线下项目在活动期间签到，教师可在归档前补签；线上项目报名后直接提交成果。</p>
    </template>

    <template #default="{ item, student, owner, pending, act, scopeOrgs }">
      <p class="muted">活动时间：{{ date(item.startsAt) }} 至 {{ date(item.endsAt) }} ·
        项目类型：{{ item.mode === 'ONLINE' ? '线上实践（无需签到）' : '线下实践（需签到）' }}</p>
      <div v-if="item.status === 'PUBLISHED'" class="module-buttons">
        <el-button v-if="student && !owner && !item.participants.length" type="primary" :disabled="pending"
          @click="act('signup')">我要报名</el-button>
        <el-button v-if="!student && scopeOrgs.some(org => org.id === item.scopeOrgId)"
          :disabled="pending" @click="archive(act)">归档项目</el-button>
        <span v-if="student && owner" class="notice">创建人不能参加本项目。</span>
      </div>
      <h2 v-if="item.participants.length">{{ student ? '我的参与记录' : '报名与成果审核' }}</h2>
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
        <template v-if="item.status === 'PUBLISHED'">
          <el-button v-if="item.mode !== 'ONLINE' && row.status === 'SIGNED' && (student || row.studentId !== identity.id)"
            type="primary" :disabled="pending"
            @click="act(student ? 'checkin' : `participants/${row.studentId}/checkin`)">
            {{ student ? '现场签到' : '补录签到' }}
          </el-button>
          <form v-if="student && (item.mode === 'ONLINE' ? ['SIGNED', 'REJECTED'] : ['CHECKED', 'REJECTED']).includes(row.status)"
            @submit.prevent="submitResult(row, act)">
            <label>实践成果
              <textarea class="field" v-model.trim="content[row.id]" maxlength="5000" required
                placeholder="记录服务内容和收获，可补充成果链接" />
            </label>
            <label>成果附件（最多 5 个，PNG/JPEG/PDF/DOCX/XLSX，单个不超过 10 MB）
              <input class="field" type="file" multiple accept=".png,.jpg,.jpeg,.pdf,.docx,.xlsx"
                :disabled="pending" @change="attachments[row.id] = Array.from($event.target.files || [])" />
            </label>
            <el-button native-type="submit" type="primary" :disabled="pending">提交成果</el-button>
          </form>
          <ReviewButtons v-if="!student && row.studentId !== identity.id && row.status === 'SUBMITTED'"
            :pending="pending" @decide="act(`participants/${row.studentId}/review`, $event)" />
        </template>
      </section>
    </template>
  </ModuleBoard>
</template>
