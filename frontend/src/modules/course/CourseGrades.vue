<script setup>
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { identity, canManageDirectory } from '../../core/session'
import { http } from '../../core/api'
import AwardProof from '../../core/components/AwardProof.vue'

const props = defineProps({ course: Object, act: Function, pending: Boolean })
const inputs = ref({})
const histories = ref({})
const reason = ref('')
const withdrawing = ref(null)
const busy = ref(false)
const subjective = computed(() => props.course.questions.filter(q => q.type === 'TEXT'))
const maximum = computed(() => subjective.value.reduce((sum, q) => sum + q.points, 0))
const watched = entry => entry.progress.reduce((sum, row) => sum + row.watched, 0)
const duration = computed(() => props.course.lessons.reduce((sum, row) => sum + row.duration, 0))
const answerOf = (attempt, question) => {
  const index = props.course.questions.findIndex(q => q.id === question.id)
  return index >= 0 ? attempt.answers[index] : ''
}
const attemptKey = computed(() => props.course.enrollments
  .flatMap(entry => entry.attempts.map(a => `${a.id}:${a.publishedAt || ''}:${a.savedAt || ''}`)).join('|'))

const loaded = {}
async function loadGrading() {
  for (const entry of props.course.enrollments) {
    for (const attempt of entry.attempts) {
      const key = `${attempt.id}:${attempt.savedAt || ''}:${attempt.publishedAt || ''}`
      if (loaded[attempt.id] === key) continue
      loaded[attempt.id] = key
      try {
        const [items, changes] = await Promise.all([
          http.get(`/course/courses/${props.course.id}/attempts/${attempt.id}/items`),
          http.get(`/course/courses/${props.course.id}/attempts/${attempt.id}/changes`),
        ])
        const values = {}
        for (const q of subjective.value) values[q.id] = items.find(row => row.questionId === q.id)?.score ?? ''
        inputs.value = { ...inputs.value, [attempt.id]: values }
        histories.value = { ...histories.value, [attempt.id]: changes }
      } catch { /* 已发布或非管理范围时忽略，不影响列表展示 */ }
    }
  }
}
watch(attemptKey, () => {
  const next = { ...inputs.value }
  for (const entry of props.course.enrollments) for (const attempt of entry.attempts) {
    if (!next[attempt.id]) next[attempt.id] = {}
  }
  inputs.value = next
  loadGrading()
}, { immediate: true })

async function save(attempt) {
  const values = inputs.value[attempt.id] || {}
  if (subjective.value.some(q => values[q.id] === '' || values[q.id] == null)) {
    return ElMessage.warning('请为每道主观题填写得分')
  }
  const items = subjective.value.map(q => ({ questionId: q.id, score: Number(values[q.id]) }))
  busy.value = true
  try {
    if (await props.act(`attempts/${attempt.id}/save`, { items, reason: reason.value.trim() })) {
      reason.value = ''
      inputs.value = { ...inputs.value, [attempt.id]: undefined }
    }
  } finally { busy.value = false }
}

async function publish(attempt) {
  if (subjective.value.length && !attempt.savedAt) {
    return ElMessage.warning('请先保存逐题评分，再发布成绩')
  }
  const manualScore = subjective.value.length ? Number(attempt.manualScore ?? 0) : 0
  const score = attempt.objectiveScore + manualScore
  if (window.confirm(`确认发布 ${score} 分？发布后不可重复评分，及格将自动发放时长与证书。`)) {
    await props.act(`attempts/${attempt.id}/publish`, { manualScore })
  }
}

async function withdraw(attempt) {
  if (await props.act(`attempts/${attempt.id}/withdraw`, { reason: reason.value.trim() })) {
    withdrawing.value = null
    reason.value = ''
  }
}
</script>

<template>
  <details class="module-block" :open="course.status === 'PENDING'">
    <summary>固定试卷 · 共 {{ course.questions.length }} 题</summary>
    <div v-for="(q, i) in course.questions" :key="q.id" class="module-copy">
      <strong>{{ i + 1 }}. {{ q.prompt }}（{{ q.points }} 分）</strong>
      <p v-for="(text, n) in q.options" :key="n">{{ 'ABCDEFGH'[n] }}. {{ text }}</p>
      <p class="muted">{{ q.type === 'TEXT' ? '主观题 · 人工评分' : `标准答案：${q.answer}` }}</p>
    </div>
  </details>
  <template v-if="course.status === 'OPEN'">
    <h2>学习进度与成绩</h2>
    <p v-if="!course.enrollments.length" class="empty">当前范围内还没有学生选课。</p>
    <section v-for="entry in course.enrollments" :key="entry.id" class="module-block">
      <div class="heading">
        <strong>{{ entry.studentName }}</strong>
        <span class="muted">已学习 {{ watched(entry) }} / {{ duration }} 秒</span>
      </div>
      <AwardProof :record="entry" :title="course.title" kind="在线课程" />
      <article v-for="attempt in entry.attempts" :key="attempt.id">
        <p class="muted">提交时间：{{ attempt.submittedAt.replace('T', ' ') }}</p>
        <p v-if="histories[attempt.id]?.length" class="muted">
          评分记录：
          <template v-for="(change, i) in histories[attempt.id]" :key="change.id">
            {{ i ? '；' : '' }}{{ change.createdAt.replace('T', ' ').slice(0, 16) }}
            {{ change.actorName }} {{ change.beforeScore ?? '未评' }} → {{ change.afterScore }} 分
            <template v-if="change.reason">（{{ change.reason }}）</template>
          </template>
        </p>
        <p v-if="attempt.withdrawnAt" class="notice">成绩已撤回：{{ attempt.withdrawReason }}</p>
        <template v-else-if="attempt.publishedAt">
          <p>已发布 · 总分 {{ attempt.objectiveScore + attempt.manualScore }} 分
            （客观题 {{ attempt.objectiveScore }}，主观题 {{ attempt.manualScore }}）
            <span v-if="attempt.savedAt" class="muted">· 于 {{ attempt.savedAt.replace('T', ' ') }} 完成评分</span>
          </p>
          <template v-if="canManageDirectory && attempt.id === entry.attempts[0].id">
            <el-button v-if="withdrawing !== attempt.id" link type="danger" :disabled="pending"
              @click="withdrawing = attempt.id; reason = ''">撤回成绩</el-button>
            <form v-else @submit.prevent="withdraw(attempt)">
              <p class="notice">撤回后，本次时长和证明一并作废，学生需重新考试。</p>
              <label>撤回原因<textarea class="field" v-model.trim="reason" required maxlength="500" /></label>
              <el-button :disabled="pending" @click="withdrawing = null">取消</el-button>
              <el-button native-type="submit" type="danger" :disabled="pending || !reason">确认撤回</el-button>
            </form>
          </template>
        </template>
        <form v-else @submit.prevent="publish(attempt)">
          <p class="module-copy" v-for="(answer, i) in attempt.answers" :key="i">
            {{ i + 1 }}. {{ course.questions[i].prompt }}（{{ course.questions[i].points }} 分）<br />回答：{{ answer }}
          </p>
          <strong>客观题得分：{{ attempt.objectiveScore }} 分</strong>
          <template v-if="subjective.length">
            <p class="notice" v-if="attempt.savedAt">
              评分已保存（{{ attempt.savedAt.replace('T', ' ') }}），主观题合计 {{ attempt.manualScore }} 分，尚未发布。
            </p>
            <section v-for="(q, n) in subjective" :key="q.id" class="module-block">
              <strong>主观题 {{ n + 1 }}（满分 {{ q.points }} 分）：{{ q.prompt }}</strong>
              <p class="module-copy">学生回答：{{ answerOf(attempt, q) }}</p>
              <label>得分
                <input class="field" type="number" min="0" :max="q.points" required :disabled="busy || pending"
                  v-model.number="inputs[attempt.id][q.id]" />
              </label>
            </section>
          </template>
          <label v-if="subjective.length">评分说明（可选）<input class="field" maxlength="500" v-model.trim="reason" /></label>
          <div class="module-buttons">
            <el-button v-if="subjective.length" native-type="button" :disabled="busy || pending || identity.id === entry.studentId"
              @click="save(attempt)">保存评分</el-button>
            <el-button native-type="submit" type="primary" :disabled="busy || pending || identity.id === entry.studentId">
              发布成绩
            </el-button>
            <span class="muted">主观题合计满分 {{ maximum }} 分，保存后需再点击发布。</span>
          </div>
        </form>
      </article>
    </section>
  </template>
</template>

<style scoped>
summary { cursor: pointer; color: var(--el-color-primary); font-weight: 600; }
article { border-left: 3px solid var(--line); padding-left: 14px; margin-top: 12px; }
</style>