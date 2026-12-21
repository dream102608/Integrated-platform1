<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { http } from '../../core/api'
import { useAction } from '../../core/session'
import AwardProof from '../../core/components/AwardProof.vue'

const props = defineProps({ course: Object, act: Function, reload: Function, pending: Boolean })
const enrollment = computed(() => props.course.enrollments[0])
const latest = computed(() => enrollment.value.attempts[0])
const selected = ref(props.course.lessons[0])
const progress = ref({})
const video = ref(null)
const answers = ref({})
const { error, run } = useAction()
const letters = 'ABCDEFGH'
let lastPosition = 0
let active = true
let queue = Promise.resolve()

watch(enrollment, e => {
  progress.value = Object.fromEntries(e.progress.map(p => [p.lessonId, p]))
}, { immediate: true })
onBeforeUnmount(() => {
  report('pause')
  active = false
})

function resume() {
  const saved = progress.value[selected.value.id]
  if (saved && saved.position < selected.value.duration) video.value.currentTime = saved.position
}

// 仅提交本次实际播放的秒数。播放、暂停、跳转按顺序入队，避免网络慢时旧断点覆盖新断点。
// 后端还要核对服务端时间及课时上限；页面只显示后端确认的累计时长。
function report(kind) {
  const player = video.value
  if (!player || player.seeking) return
  const lesson = selected.value
  const position = Math.min(player.ended ? Math.round(player.currentTime) : Math.floor(player.currentTime), lesson.duration)
  const delta = position - lastPosition
  if (kind === 'tick' && (player.paused || delta < 10)) return
  const seconds = kind === 'start' ? 0 : Math.max(0, Math.min(30, delta))
  if (!seconds && kind !== 'start') return
  lastPosition = position
  const path = `/course/courses/${props.course.id}/progress`
  queue = queue.then(() => run(async () => {
    const result = await http.post(path, { lessonId: lesson.id, position, seconds })
    if (!active) return
    progress.value[lesson.id] = result
    const done = props.course.lessons.every(l => !l.required || progress.value[l.id]?.watched >= l.duration)
    if (done && !props.course.questions.length) await props.reload()
  }))
}

function select(lesson) {
  if (lesson.id === selected.value.id) return
  report('pause')
  lastPosition = 0
  selected.value = lesson
}

function choose(q, letter, checked) {
  const choices = new Set(answers.value[q.id] || '')
  if (checked) choices.add(letter)
  else choices.delete(letter)
  answers.value[q.id] = [...choices].sort().join('')
}

async function submit() {
  const values = props.course.questions.map(q => answers.value[q.id] || '')
  if (await props.act('attempts', { answers: values })) answers.value = {}
}
</script>

<template>
  <AwardProof :record="enrollment" :title="course.title" kind="在线课程" />
  <h2>课程学习</h2>
  <button v-for="lesson in course.lessons" :key="lesson.id" class="module-tab"
    :class="{ selected: selected.id === lesson.id }" @click="select(lesson)">
    <strong>{{ lesson.chapter }} · {{ lesson.title }}</strong>
    <span>{{ lesson.required ? '必修' : '选修' }} · 已学习 {{ progress[lesson.id]?.watched || 0 }} / {{ lesson.duration }} 秒</span>
  </button>
  <video :key="selected.id" ref="video" :src="selected.url" controls playsinline preload="metadata"
    @loadedmetadata="resume" @playing="report('start')" @seeked="report('start')" @timeupdate="report('tick')"
    @pause="report('pause')" @ended="report('pause')" @error="error = '视频无法播放，请联系授课教师检查视频地址。'" />
  <p v-if="selected.materialUrl" class="module-buttons">
    <a :href="selected.materialUrl" target="_blank" rel="noopener noreferrer">打开本课时资料</a>
  </p>
  <p v-if="error" class="error" role="alert">{{ error }}</p>
  <p class="muted">约每 10 秒保存一次，暂停时也会保存。拖动只更新断点；剩余时长可重播补足。</p>
  <h2>结课考试</h2>
  <p v-for="attempt in enrollment.attempts" :key="attempt.id" class="module-copy">
    {{ attempt.submittedAt.replace('T', ' ') }} ·
    <template v-if="attempt.withdrawnAt">成绩已撤回：{{ attempt.withdrawReason }}，本次证明无效。</template>
    <template v-else-if="attempt.publishedAt">总分 {{ attempt.objectiveScore + attempt.manualScore }} 分
      （客观题 {{ attempt.objectiveScore }}，主观题 {{ attempt.manualScore }}）</template>
    <template v-else>已交卷，等待成绩发布</template>
  </p>
  <p v-if="!course.questions.length" class="notice">完成所有必修课时后即可考试。</p>
  <form v-else-if="!enrollment.certificateNo && (!latest || latest.publishedAt)" @submit.prevent="submit">
    <section class="module-block" v-for="(q, i) in course.questions" :key="q.id">
      <strong>{{ i + 1 }}. {{ q.prompt }}（{{ q.points }} 分{{ q.type === 'MULTIPLE' ? '，多选' : '' }}）</strong>
      <textarea v-if="q.type === 'TEXT'" class="field" maxlength="2000" required v-model.trim="answers[q.id]" aria-label="主观题答案" />
      <label v-for="(option, n) in q.options" :key="n">
        <input v-if="q.type === 'MULTIPLE'" type="checkbox" :checked="answers[q.id]?.includes(letters[n])"
          @change="choose(q, letters[n], $event.target.checked)" />
        <input v-else type="radio" :name="`answer-${q.id}`" :value="letters[n]" v-model="answers[q.id]" required />
        {{ letters[n] }}. {{ option }}
      </label>
    </section>
    <el-button type="primary" native-type="submit" :disabled="pending || course.questions.some(q => !answers[q.id])">
      {{ latest ? '提交重考答卷' : '提交答卷' }}
    </el-button>
  </form>
</template>

<style scoped>
video { width: 100%; max-height: 440px; background: #10211e; border-radius: 10px; margin: 14px 0; }
</style>
