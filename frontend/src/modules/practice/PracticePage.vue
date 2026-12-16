<script setup>
import { ref } from 'vue'
import { identity } from '../../core/session'
import ModuleBoard from '../../core/components/ModuleBoard.vue'
import ReviewButtons from '../../core/components/ReviewButtons.vue'
import AwardProof from '../../core/components/AwardProof.vue'

const states = { SIGNED: '已报名', CHECKED: '已签到', SUBMITTED: '成果待审', REJECTED: '需重交', PASSED: '已通过' }
const records = item => item.participants
const date = value => value?.replace('T', ' ').slice(0, 16)
const draft = item => ({ startsAt: item?.startsAt?.slice(0, 16), endsAt: item?.endsAt?.slice(0, 16) })
const content = ref({})

function summary(item, student) {
  if (student) return states[item.participants[0]?.status] || '未报名'
  return `${item.participants.length} 人报名 · ${item.participants.filter(p => p.status === 'SUBMITTED').length} 待审`
}

function archive(act) {
  if (window.confirm('归档后不能再报名、签到或重交成果。确定归档？')) act('archive')
}
</script>

<template>
  <ModuleBoard title="公益实践" noun="项目" endpoint="/practice/projects" :draft="draft" :records="records" :summary="summary">
    <template #fields="{ form }">
      <div class="module-fields">
        <label>开始时间<input v-model="form.startsAt" class="field" type="datetime-local" required /></label>
        <label>结束时间<input v-model="form.endsAt" class="field" type="datetime-local" :min="form.startsAt" required /></label>
      </div>
      <p class="muted">本班在校学生可在活动结束前报名，活动期间签到；教师可在归档前补签。</p>
    </template>

    <template #default="{ item, student, owner, pending, act }">
      <p class="muted">活动时间：{{ date(item.startsAt) }} 至 {{ date(item.endsAt) }}</p>
      <div v-if="item.status === 'PUBLISHED'" class="module-buttons">
        <el-button v-if="student && !owner && !item.participants.length" type="primary" :disabled="pending"
          @click="act('signup')">我要报名</el-button>
        <el-button v-if="!student" :disabled="pending" @click="archive(act)">归档项目</el-button>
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
        <p v-if="row.reason" class="notice">请修改后重新提交：{{ row.reason }}</p>
        <AwardProof :record="row" :title="item.title" kind="公益实践" />
        <template v-if="item.status === 'PUBLISHED'">
          <el-button v-if="row.status === 'SIGNED' && (student || row.studentId !== identity.id)"
            type="primary" :disabled="pending"
            @click="act(student ? 'checkin' : `participants/${row.studentId}/checkin`)">
            {{ student ? '现场签到' : '补录签到' }}
          </el-button>
          <form v-if="student && ['CHECKED', 'REJECTED'].includes(row.status)"
            @submit.prevent="act('submissions', { content: content[row.id] })">
            <label>实践成果
              <textarea class="field" v-model.trim="content[row.id]" maxlength="5000" required
                placeholder="记录服务内容和收获，也可附上成果链接" />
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
