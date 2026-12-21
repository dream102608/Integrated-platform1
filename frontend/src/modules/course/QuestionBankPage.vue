<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { courseQuestionBank, orgs, http } from '../../core/api'
import { activeGrant, identity, useAction } from '../../core/session'

const types = { SINGLE: '单选题', MULTIPLE: '多选题', BOOLEAN: '判断题', TEXT: '主观题' }
const difficulties = { EASY: '简单', MEDIUM: '中等', HARD: '困难' }
const statuses = { ACTIVE: '启用', DISABLED: '已停用' }
const { run, pending, error } = useAction()

const questions = ref([])
const orgOptions = ref([])
const courseOptions = ref([])
const keyword = ref('')
const typeFilter = ref('')
const difficultyFilter = ref('')
const statusFilter = ref('')
const dialog = ref(false)
const form = ref(null)
const importFile = ref(null)
const importTarget = ref('ORGANIZATION')
const importOrgId = ref(null)
const importCourseId = ref(null)
const importResult = ref(null)
const importing = ref(false)

const isPlatformAdmin = computed(() => activeGrant.value?.roleCode === 'PLATFORM_ADMIN')

function scopeLabel(q) {
  if (q.courseId) return `课程：${q.courseTitle || '课程 #' + q.courseId}`
  if (q.ownerOrgId) return `组织：${q.ownerName || '组织 #' + q.ownerOrgId}`
  return '公共题库'
}

async function load() {
  await run(async () => {
    questions.value = await courseQuestionBank.manage({
      type: typeFilter.value || undefined,
      difficulty: difficultyFilter.value || undefined,
      status: statusFilter.value || undefined,
      keyword: keyword.value.trim() || undefined,
    })
  })
}

async function loadOptions() {
  try {
    const tree = await orgs.tree()
    orgOptions.value = tree.filter(node => node.status === 'ACTIVE' && node.orgType !== 'PLATFORM')
      .map(node => ({ id: node.id, name: node.orgName }))
    if (!importOrgId.value) importOrgId.value = orgOptions.value[0]?.id ?? null
  } catch { orgOptions.value = [] }
  try {
    const courses = await http.get('/course/courses')
    courseOptions.value = courses.filter(c => c.creatorId === identity.value?.id && ['DRAFT', 'REJECTED'].includes(c.status))
    if (!importCourseId.value) importCourseId.value = courseOptions.value[0]?.id ?? null
  } catch { courseOptions.value = [] }
}

onMounted(async () => { await loadOptions(); await load() })

function blankForm() {
  return {
    id: null, type: 'SINGLE', prompt: '', options: ['', ''], answer: '', points: 5,
    difficulty: 'MEDIUM', tags: '', knowledge: '', explanation: '',
    scope: 'ORGANIZATION', ownerOrgId: orgOptions.value[0]?.id ?? null, courseId: courseOptions.value[0]?.id ?? null,
  }
}

function openCreate() {
  form.value = blankForm()
  dialog.value = true
}

function openEdit(q) {
  const options = Array.isArray(q.choices) ? q.choices : JSON.parse(q.choices || '[]')
  form.value = {
    id: q.id, type: q.type, prompt: q.prompt, options: [...options], answer: q.answer,
    points: q.defaultPoints, difficulty: q.difficulty || 'MEDIUM', tags: q.tags || '',
    knowledge: q.knowledge || '', explanation: q.explanation || '',
    scope: q.courseId ? 'COURSE' : q.ownerOrgId ? 'ORGANIZATION' : 'PUBLIC',
    ownerOrgId: q.ownerOrgId, courseId: q.courseId,
  }
  dialog.value = true
}

function changeType() {
  const q = form.value
  q.answer = ''
  q.options = q.type === 'TEXT' ? [] : q.type === 'BOOLEAN' ? ['正确', '错误'] : ['', '']
}

function payload(q) {
  const base = {
    type: q.type, prompt: q.prompt, options: q.options, answer: q.type === 'TEXT' ? '' : q.answer,
    points: q.points, explanation: q.explanation, difficulty: q.difficulty, tags: q.tags, knowledge: q.knowledge,
  }
  if (q.id) return { ...base, ownerOrgId: q.ownerOrgId ?? null, courseId: q.courseId ?? null }
  if (q.scope === 'PUBLIC') return { ...base, ownerOrgId: null, courseId: null }
  if (q.scope === 'COURSE') return { ...base, ownerOrgId: null, courseId: q.courseId }
  return { ...base, ownerOrgId: q.ownerOrgId, courseId: null }
}

async function saveQuestion() {
  const q = form.value
  if (q.scope === 'COURSE' && !q.courseId) return ElMessage.warning('请选择所属课程')
  if (q.scope === 'ORGANIZATION' && !q.ownerOrgId) return ElMessage.warning('请选择所属组织')
  await run(async () => {
    if (q.id) await courseQuestionBank.update(q.id, payload(q))
    else await courseQuestionBank.create(payload(q))
    ElMessage.success(q.id ? '题目已更新' : '题目已新增')
    dialog.value = false
    await load()
  })
}

async function toggleStatus(q) {
  const enable = q.status === 'DISABLED'
  try {
    await ElMessageBox.confirm(`确认${enable ? '启用' : '停用'}这道题？`, '操作确认', { type: 'warning' })
  } catch { return }
  await run(async () => {
    if (enable) await courseQuestionBank.enable(q.id)
    else await courseQuestionBank.disable(q.id)
    ElMessage.success(enable ? '题目已启用' : '题目已停用')
    await load()
  })
}

async function importQuestions() {
  if (!importFile.value) return ElMessage.warning('请选择 XLSX 文件')
  const owner = importTarget.value === 'ORGANIZATION' ? importOrgId.value : null
  const course = importTarget.value === 'COURSE' ? importCourseId.value : null
  if (importTarget.value === 'ORGANIZATION' && !owner) return ElMessage.warning('请选择所属组织')
  if (importTarget.value === 'COURSE' && !course) return ElMessage.warning('请选择所属课程')
  importing.value = true
  importResult.value = null
  try {
    importResult.value = await courseQuestionBank.import(owner, importFile.value, course)
    ElMessage.success(`新增 ${importResult.value.imported} 道，重复 ${importResult.value.duplicates} 道，问题 ${importResult.value.errors.length} 行`)
    importFile.value = null
    await load()
  } catch (err) { ElMessage.error(err.message) } finally { importing.value = false }
}
</script>

<template>
  <section class="panel question-bank">
    <div class="heading">
      <div>
        <h1>题库管理</h1>
        <p class="muted">维护公共题库、本组织题库和本人课程题库，支持筛选、编辑、停用与 Excel 导入。</p>
      </div>
      <el-button type="primary" @click="openCreate">新增题目</el-button>
    </div>
    <p v-if="error" role="alert" class="error">{{ error }}</p>

    <div class="filter-grid">
      <label>关键词<input class="field" v-model.trim="keyword" placeholder="按题干搜索" maxlength="100" @keyup.enter="load" /></label>
      <label>题型
        <select class="field" v-model="typeFilter" @change="load">
          <option value="">全部题型</option>
          <option v-for="(name, key) in types" :key="key" :value="key">{{ name }}</option>
        </select>
      </label>
      <label>难度
        <select class="field" v-model="difficultyFilter" @change="load">
          <option value="">全部难度</option>
          <option v-for="(name, key) in difficulties" :key="key" :value="key">{{ name }}</option>
        </select>
      </label>
      <label>状态
        <select class="field" v-model="statusFilter" @change="load">
          <option value="">全部状态</option>
          <option v-for="(name, key) in statuses" :key="key" :value="key">{{ name }}</option>
        </select>
      </label>
      <el-button :loading="pending" @click="load">查询</el-button>
    </div>

    <section class="module-block">
      <h2>从 Excel 导入</h2>
      <p class="muted">模板列：题型、题干、选项A、选项B、选项C、选项D、正确答案、默认分值（可选：题目解析、难度、标签、知识点）。难度可填 EASY/MEDIUM/HARD 或 简单/中等/困难。</p>
      <div class="filter-grid">
        <label>XLSX 文件<input class="field" type="file" accept=".xlsx" @change="importFile = $event.target.files?.[0] || null" /></label>
        <label>导入位置
          <select class="field" v-model="importTarget">
            <option value="ORGANIZATION">组织题库</option>
            <option v-if="courseOptions.length" value="COURSE">课程题库</option>
            <option v-if="isPlatformAdmin" value="PUBLIC">公共题库</option>
          </select>
        </label>
        <label v-if="importTarget === 'ORGANIZATION'">所属组织
          <select class="field" v-model="importOrgId">
            <option v-for="org in orgOptions" :key="org.id" :value="org.id">{{ org.name }}</option>
          </select>
        </label>
        <label v-if="importTarget === 'COURSE'">所属课程
          <select class="field" v-model="importCourseId">
            <option v-for="course in courseOptions" :key="course.id" :value="course.id">{{ course.title }}</option>
          </select>
        </label>
      </div>
      <el-button :loading="importing" :disabled="!importFile" @click="importQuestions">导入题目</el-button>
      <div v-if="importResult" class="module-block">
        <p>共 {{ importResult.total }} 行：新增 {{ importResult.imported }} 道，重复 {{ importResult.duplicates }} 道，问题 {{ importResult.errors.length }} 行。</p>
        <table v-if="importResult.errors.length" class="error-table">
          <thead><tr><th>行号</th><th>说明</th></tr></thead>
          <tbody>
            <tr v-for="(row, i) in importResult.errors" :key="i"><td>{{ row.rowNo }}</td><td>{{ row.message }}</td></tr>
          </tbody>
        </table>
      </div>
    </section>

    <section class="module-block">
      <h2>题目列表（{{ questions.length }}）</h2>
      <p v-if="!questions.length && !pending" class="empty">暂无符合条件的题目。</p>
      <article v-for="q in questions" :key="q.id" class="question-card" :class="{ disabled: q.status === 'DISABLED' }">
        <div class="heading">
          <strong>{{ types[q.type] }} · {{ q.prompt }}</strong>
          <span class="badge">{{ statuses[q.status] }} · {{ difficulties[q.difficulty] || '中等' }} · {{ q.defaultPoints }} 分</span>
        </div>
        <p v-if="Array.isArray(q.choices) && q.choices.length" class="muted">
          {{ q.choices.map((text, i) => `${'ABCDEFGH'[i]}. ${text}`).join('　') }}
        </p>
        <p v-if="q.type !== 'TEXT'" class="muted">标准答案：{{ q.answer }}</p>
        <p class="muted">来源：{{ scopeLabel(q) }}<template v-if="q.tags"> · 标签：{{ q.tags }}</template><template v-if="q.knowledge"> · 知识点：{{ q.knowledge }}</template></p>
        <p v-if="q.explanation" class="module-copy">解析：{{ q.explanation }}</p>
        <div v-if="q.creatorId === identity?.id" class="module-buttons">
          <el-button v-if="q.status === 'ACTIVE'" link type="primary" @click="openEdit(q)">编辑</el-button>
          <el-button link type="danger" @click="toggleStatus(q)">{{ q.status === 'ACTIVE' ? '停用' : '启用' }}</el-button>
        </div>
      </article>
    </section>

    <el-dialog v-model="dialog" :title="form?.id ? '编辑题目' : '新增题目'" width="min(720px, 94vw)">
      <form v-if="form" @submit.prevent="saveQuestion">
        <div class="filter-grid">
          <label>题型
            <select class="field" v-model="form.type" :disabled="!!form.id" @change="changeType">
              <option v-for="(name, key) in types" :key="key" :value="key">{{ name }}</option>
            </select>
          </label>
          <label>难度
            <select class="field" v-model="form.difficulty">
              <option v-for="(name, key) in difficulties" :key="key" :value="key">{{ name }}</option>
            </select>
          </label>
          <label>默认分值<input class="field" type="number" min="1" max="100" required v-model.number="form.points" /></label>
        </div>
        <template v-if="!form.id">
          <div class="filter-grid">
            <label>所属题库
              <select class="field" v-model="form.scope">
                <option value="ORGANIZATION">组织题库</option>
                <option v-if="courseOptions.length" value="COURSE">课程题库</option>
                <option v-if="isPlatformAdmin" value="PUBLIC">公共题库</option>
              </select>
            </label>
            <label v-if="form.scope === 'ORGANIZATION'">所属组织
              <select class="field" v-model="form.ownerOrgId">
                <option v-for="org in orgOptions" :key="org.id" :value="org.id">{{ org.name }}</option>
              </select>
            </label>
            <label v-if="form.scope === 'COURSE'">所属课程
              <select class="field" v-model="form.courseId">
                <option v-for="course in courseOptions" :key="course.id" :value="course.id">{{ course.title }}</option>
              </select>
            </label>
          </div>
        </template>
        <label>题干<textarea class="field" required maxlength="1000" v-model.trim="form.prompt" /></label>
        <div v-if="form.type !== 'TEXT'" class="filter-grid">
          <label v-for="(_, n) in form.options" :key="n">选项 {{ 'ABCDEFGH'[n] }}
            <input class="field" required maxlength="300" v-model.trim="form.options[n]" :readonly="form.type === 'BOOLEAN'" />
          </label>
        </div>
        <div v-if="['SINGLE', 'MULTIPLE'].includes(form.type)" class="module-buttons">
          <el-button :disabled="form.options.length >= 8" @click="form.options.push('')">添加选项</el-button>
          <el-button :disabled="form.options.length <= 2" @click="form.options.pop(); form.answer = ''">移除末项</el-button>
        </div>
        <label v-if="form.type !== 'TEXT'">正确答案（{{ form.type === 'MULTIPLE' ? '按字母顺序，如 AC' : '如 A' }}）
          <input class="field" required pattern="[A-H]+" v-model.trim="form.answer" />
        </label>
        <div class="filter-grid">
          <label>标签<input class="field" maxlength="200" v-model.trim="form.tags" placeholder="多个标签用逗号分隔" /></label>
          <label>知识点<input class="field" maxlength="200" v-model.trim="form.knowledge" /></label>
        </div>
        <label>题目解析（可选）<textarea class="field" maxlength="1000" v-model.trim="form.explanation" /></label>
        <div class="module-buttons">
          <el-button @click="dialog = false">取消</el-button>
          <el-button type="primary" native-type="submit" :loading="pending">保存</el-button>
        </div>
      </form>
    </el-dialog>
  </section>
</template>

<style scoped>
.question-bank .filter-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(170px, 100%), 1fr)); gap: 0 12px; align-items: end; margin: 10px 0; }
.question-bank .filter-grid .field { display: block; margin-top: 6px; }
.question-bank textarea.field { min-height: 78px; padding: 8px; resize: vertical; }
.question-card { border: 1px solid var(--line); border-radius: 9px; padding: 12px 14px; margin-top: 10px; }
.question-card.disabled { opacity: 0.65; }
.error-table { width: 100%; border-collapse: collapse; margin-top: 8px; font-size: 14px; }
.error-table th, .error-table td { border: 1px solid var(--line); padding: 6px 8px; text-align: left; }
</style>