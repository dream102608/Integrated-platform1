<script setup>
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { courseQuestionBank, http } from '../../core/api'
import { activeGrant } from '../../core/session'

const props = defineProps({ form: Object, courseId: Number })
const types = { SINGLE: '单选题', MULTIPLE: '多选题', BOOLEAN: '判断题', TEXT: '主观题' }
const total = computed(() => props.form.questions.reduce((sum, q) => sum + Number(q.points), 0))
const bank = ref([])
const selectedBank = ref([])
const importFile = ref(null)
const importTarget = ref('ORGANIZATION')

async function loadBank() {
  try { bank.value = await courseQuestionBank.list(props.courseId ?? null) } catch { bank.value = [] }
}
watch(() => [props.form.classId, props.courseId], ([, courseId]) => {
  importTarget.value = courseId ? 'COURSE' : 'ORGANIZATION'
  loadBank()
}, { immediate: true })

function addFromBank() {
  const byId = new Map(bank.value.map(question => [question.id, question]))
  for (const id of selectedBank.value) {
    const q = byId.get(id)
    if (!q || props.form.questions.length >= 100) break
    const options = Array.isArray(q.choices) ? q.choices : JSON.parse(q.choices || '[]')
    props.form.questions.push({ type: q.type, prompt: q.prompt, options: [...options],
      answer: q.answer, points: q.defaultPoints })
  }
  selectedBank.value = []
}

async function saveToBank(question) {
  try {
    const destination = props.courseId ? { courseId: props.courseId } : { ownerOrgId: props.form.classId }
    await courseQuestionBank.create({ ...destination, type: question.type, prompt: question.prompt,
      options: question.options, answer: question.answer, points: question.points || 1 })
    ElMessage.success(props.courseId ? '已保存到本课程题库' : '已保存到当前组织题库')
    await loadBank()
  } catch (error) { ElMessage.error(error.message) }
}

async function saveToPublicBank(question) {
  try {
    await courseQuestionBank.create({ ownerOrgId: null, courseId: null, type: question.type, prompt: question.prompt,
      options: question.options, answer: question.answer, points: question.points || 1 })
    ElMessage.success('已保存到公共题库')
    await loadBank()
  } catch (error) { ElMessage.error(error.message) }
}

async function importQuestions() {
  if (!importFile.value) return
  try {
    const owner = importTarget.value === 'ORGANIZATION' ? props.form.classId : null
    const course = importTarget.value === 'COURSE' ? props.courseId : null
    const result = await courseQuestionBank.import(owner, importFile.value, course)
    ElMessage.success(`题库导入：新增 ${result.imported} 道，重复 ${result.duplicates} 道，错误 ${result.errors.length} 行`)
    importFile.value = null
    await loadBank()
  } catch (error) { ElMessage.error(error.message) }
}

function addLesson() {
  const lessons = props.form.lessons
  lessons.push({ chapter: lessons.at(-1).chapter, title: '', url: '', materialUrl: '', duration: null, required: true })
}
function moveLesson(index, delta) {
  const lessons = props.form.lessons
  const target = index + delta
  if (target < 0 || target >= lessons.length) return
  const [lesson] = lessons.splice(index, 1)
  lessons.splice(target, 0, lesson)
}
async function checkVideo(lesson) {
  if (!lesson.url) return ElMessage.warning('请先填写视频地址')
  try {
    const result = await http.post('/course/courses/check-video', { url: lesson.url })
    if (result.reachable) ElMessage.success(`${result.message}（HTTP ${result.status}${result.contentType ? '，' + result.contentType : ''}）`)
    else ElMessage.warning(result.message)
  } catch (error) { ElMessage.error(error.message) }
}
function addQuestion() {
  props.form.questions.push({ type: 'SINGLE', prompt: '', options: ['', ''], answer: '', points: null })
}
function changeType(q) {
  q.answer = ''
  q.options = q.type === 'TEXT' ? [] : q.type === 'BOOLEAN' ? ['正确', '错误'] : ['', '']
}
</script>

<template>
  <h2>课程信息</h2>
  <div class="module-fields">
    <label>课程分类<input class="field" maxlength="50" v-model.trim="form.category" placeholder="例如：思想政治、专业技能" /></label>
    <label>授课教师<input class="field" maxlength="100" v-model.trim="form.teacherName" /></label>
    <label>授课机构<input class="field" maxlength="100" v-model.trim="form.institution" /></label>
    <label>课程负责人<input class="field" maxlength="100" v-model.trim="form.leaderName" /></label>
  </div>
  <label>课程封面图片地址（可选，HTTP/HTTPS）
    <input class="field" type="url" maxlength="1024" v-model.trim="form.coverUrl" placeholder="https://" />
  </label>
  <label>课程规则（可选）<textarea class="field" maxlength="1000" v-model.trim="form.rules"
    placeholder="例如：需完成全部必修课时后参加结课考试，60 分及格。" /></label>
  <label><input type="checkbox" v-model="form.recommended" /> 设为推荐课程</label>
  <div class="heading">
    <h2>章节与课时</h2>
    <el-button :disabled="form.lessons.length >= 50" @click="addLesson">添加课时</el-button>
  </div>
  <p class="muted">按下列顺序发布，可调整顺序。填写浏览器可播放的视频直链和实际秒数，至少设置一个必修课时。</p>
  <section v-for="(lesson, i) in form.lessons" :key="i" class="module-block">
    <div class="heading">
      <strong>课时 {{ i + 1 }}</strong>
      <span class="module-buttons">
        <el-button link :disabled="i === 0" @click="moveLesson(i, -1)">上移</el-button>
        <el-button link :disabled="i === form.lessons.length - 1" @click="moveLesson(i, 1)">下移</el-button>
        <el-button link @click="checkVideo(lesson)">检查视频</el-button>
        <el-button link type="danger" :disabled="form.lessons.length === 1" @click="form.lessons.splice(i, 1)">移除课时</el-button>
      </span>
    </div>
    <div class="module-fields">
      <label>章节<input class="field" required maxlength="100" v-model.trim="lesson.chapter" /></label>
      <label>课时名称<input class="field" required maxlength="100" v-model.trim="lesson.title" /></label>
      <label>时长（秒）<input class="field" required type="number" min="1" max="86400" v-model.number="lesson.duration" /></label>
    </div>
    <label>视频地址<input class="field" required type="url" maxlength="1024" v-model.trim="lesson.url" placeholder="https://" /></label>
    <label>课时资料地址（可选）<input class="field" type="url" maxlength="1024" v-model.trim="lesson.materialUrl" placeholder="可填写资料下载或在线预览链接" /></label>
    <label><input type="checkbox" v-model="lesson.required" /> 必修课时</label>
  </section>
  <div class="heading">
    <h2>结课试卷 · 当前共 {{ total }} / 100 分</h2>
    <el-button :disabled="form.questions.length >= 100" @click="addQuestion">添加试题</el-button>
  </div>
  <section v-if="bank.length" class="module-block">
    <h3>公共题库、组织题库与本课程题库</h3>
    <div class="module-fields">
      <el-select v-model="selectedBank" multiple filterable placeholder="选择题目加入试卷">
        <el-option v-for="question in bank" :key="question.id"
          :label="`${question.type} · ${question.prompt}`" :value="question.id" />
      </el-select>
      <el-button :disabled="!selectedBank.length || form.questions.length >= 100" @click="addFromBank">加入试卷</el-button>
    </div>
  </section>
  <section class="module-block">
    <label>从 Excel 导入题库（XLSX，题型/题干/选项A-D/正确答案/默认分值）
      <input class="field" type="file" accept=".xlsx" @change="importFile = $event.target.files?.[0] || null" />
    </label>
    <label>导入位置
      <select v-model="importTarget" class="field">
        <option value="ORGANIZATION">当前组织题库</option>
        <option v-if="courseId" value="COURSE">本课程题库</option>
        <option v-if="activeGrant?.roleCode === 'PLATFORM_ADMIN'" value="PUBLIC">公共题库</option>
      </select>
    </label>
    <el-button :disabled="!importFile" @click="importQuestions">导入题目</el-button>
  </section>
  <label>及格线<input class="field" type="number" required min="1" max="100" v-model.number="form.passScore" /></label>
  <section v-for="(q, i) in form.questions" :key="i" class="module-block">
    <div class="heading">
      <strong>第 {{ i + 1 }} 题</strong>
      <el-button link type="danger" :disabled="form.questions.length === 1" @click="form.questions.splice(i, 1)">移除试题</el-button>
    </div>
    <div class="module-fields">
      <label>题型<select class="field" v-model="q.type" @change="changeType(q)">
        <option v-for="(name, type) in types" :key="type" :value="type">{{ name }}</option>
      </select></label>
      <label>分值<input class="field" required min="1" max="100" type="number" v-model.number="q.points" /></label>
    </div>
    <label>题目<textarea class="field" required maxlength="1000" v-model.trim="q.prompt" /></label>
    <div class="module-fields">
      <label v-for="(_, n) in q.options" :key="n">选项 {{ 'ABCDEFGH'[n] }}
        <input class="field" v-model.trim="q.options[n]" required maxlength="300" :readonly="q.type === 'BOOLEAN'" />
      </label>
    </div>
    <div class="module-buttons" v-if="['SINGLE','MULTIPLE'].includes(q.type)">
      <el-button :disabled="q.options.length >= 8" @click="q.options.push('')">添加选项</el-button>
      <el-button :disabled="q.options.length <= 2" @click="q.options.pop(); q.answer = ''">移除末项</el-button>
    </div>
    <label v-if="q.type !== 'TEXT'">正确答案（{{ q.type === 'MULTIPLE' ? '按字母顺序填写，例如 AC' : '填写选项字母，例如 A' }}）
      <input class="field" v-model.trim="q.answer" required pattern="[A-H]+" :maxlength="q.type === 'MULTIPLE' ? q.options.length : 1" />
    </label>
      <el-button text @click="saveToBank(q)">{{ courseId ? '保存到本课程题库' : '保存到当前组织题库' }}</el-button>
      <el-button v-if="activeGrant?.roleCode === 'PLATFORM_ADMIN'" text @click="saveToPublicBank(q)">保存到公共题库</el-button>
  </section>
  <p v-if="total !== 100" class="notice">试卷总分应为 100 分，请调整各题分值。</p>
</template>
