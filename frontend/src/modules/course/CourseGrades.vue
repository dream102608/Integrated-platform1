<script setup>
import { computed, ref } from 'vue'
import { identity, canManageDirectory } from '../../core/session'
import AwardProof from '../../core/components/AwardProof.vue'

const props = defineProps({ course: Object, act: Function, pending: Boolean })
const manual = ref({})
const reason = ref('')
const withdrawing = ref(null)
const maximum = computed(() => props.course.questions.reduce((sum, q) => sum + (q.type === 'TEXT' ? q.points : 0), 0))
const watched = entry => entry.progress.reduce((sum, row) => sum + row.watched, 0)
const duration = computed(() => props.course.lessons.reduce((sum, row) => sum + row.duration, 0))

function publish(attempt) {
  const manualScore = maximum.value ? manual.value[attempt.id] : 0
  const score = attempt.objectiveScore + manualScore
  if (window.confirm(`确认发布 ${score} 分？发布后不可重复评分，及格将自动发放时长与证书。`)) {
    props.act(`attempts/${attempt.id}/publish`, { manualScore })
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
        <p v-if="attempt.withdrawnAt" class="notice">成绩已撤回：{{ attempt.withdrawReason }}</p>
        <template v-else-if="attempt.publishedAt">
          <p>已发布 · 总分 {{ attempt.objectiveScore + attempt.manualScore }} 分</p>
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
          <label v-if="maximum">主观题合计（满分 {{ maximum }} 分）
            <input type="number" class="field" v-model.number="manual[attempt.id]" min="0" :max="maximum" required />
          </label>
          <div class="module-buttons">
            <el-button native-type="submit" type="primary" :disabled="pending || identity.id === entry.studentId">发布成绩</el-button>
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
