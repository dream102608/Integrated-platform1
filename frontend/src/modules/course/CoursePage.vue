<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import ModuleBoard from '../../core/components/ModuleBoard.vue'
import { activeGrant } from '../../core/session'
import { http } from '../../core/api'
import CourseEditor from './CourseEditor.vue'
import CourseStudy from './CourseStudy.vue'
import CourseGrades from './CourseGrades.vue'

const materialUploads = ref([])
const allSchools = ref([])
const selection = ref({})
const categoryFilter = ref('')
const teacherFilter = ref('')
const statusFilter = ref('')

onMounted(async () => {
  try { allSchools.value = await http.get('/course/courses/schools') } catch { allSchools.value = [] }
})

async function uploadMaterials(act) {
  const data = new FormData()
  for (const file of materialUploads.value) data.append('uploads', file)
  if (await act('materials', data)) materialUploads.value = []
}

function studentState(item) {
  const enrollment = item.enrollments[0]
  if (!enrollment) return 'NOT_STARTED'
  if (enrollment.certificateNo) return 'PASSED'
  if (enrollment.attempts.length && !enrollment.attempts[0].publishedAt) return 'WAITING'
  return 'LEARNING'
}

function filterCourse(item) {
  const student = activeGrant.value?.roleCode === 'STUDENT'
  if (categoryFilter.value && !(item.category || '').includes(categoryFilter.value.trim())) return false
  if (teacherFilter.value && !`${item.teacherName || ''}${item.institution || ''}${item.leaderName || ''}`
    .includes(teacherFilter.value.trim())) return false
  if (statusFilter.value) {
    if (student ? studentState(item) !== statusFilter.value : item.status !== statusFilter.value) return false
  }
  return true
}

function isSelected(item, schoolId) {
  const list = selection.value[item.id] ?? item.schools.map(s => s.id)
  return list.includes(schoolId)
}
function toggleSchool(item, schoolId, checked) {
  const list = new Set(selection.value[item.id] ?? item.schools.map(s => s.id))
  if (checked) list.add(schoolId)
  else list.delete(schoolId)
  selection.value = { ...selection.value, [item.id]: [...list] }
}
async function saveSchools(item, reload) {
  try {
    const ids = selection.value[item.id] ?? item.schools.map(s => s.id)
    await http.put(`/course/courses/${item.id}/schools`, { schoolIds: ids })
    ElMessage.success('开放学校已更新')
    selection.value = { ...selection.value, [item.id]: undefined }
    await reload()
  } catch (error) { ElMessage.error(error.message) }
}

function exportCourse(item) {
  const rows = [['课程名称', '学生姓名', '已学习秒数', '课时总秒数', '考试状态/成绩', '有效时长', '证书编号', '发证时间']]
  const duration = item.lessons.reduce((sum, lesson) => sum + lesson.duration, 0)
  for (const entry of item.enrollments) {
    const watched = entry.progress.reduce((sum, row) => sum + row.watched, 0)
    const latest = entry.attempts[0]
    const score = latest?.withdrawnAt ? '已撤回' : latest?.publishedAt
      ? `${latest.objectiveScore + latest.manualScore}分` : latest ? '待发布' : '未考试'
    rows.push([item.title, entry.studentName, watched, duration, score,
      entry.awardedHours ?? '', entry.certificateNo ?? '', entry.issuedAt?.replace('T', ' ') ?? ''])
  }
  const quote = value => {
    const text = String(value).replaceAll('"', '""')
    return `"${/^\s*[=+@-]/.test(text) ? "'" : ''}${text}"`
  }
  const csv = rows.map(row => row.map(quote).join(',')).join('\r\n')
  const link = document.createElement('a')
  link.href = URL.createObjectURL(new Blob(['\ufeff', csv], { type: 'text/csv;charset=utf-8' }))
  link.download = `${item.title}学习成绩明细.csv`
  link.click()
  setTimeout(() => URL.revokeObjectURL(link.href), 1000)
}

const records = item => item.enrollments
const summary = (item, student) => {
  if (student) {
    const state = studentState(item)
    if (state === 'NOT_STARTED') return '未选课'
    if (state === 'PASSED') return '已结课'
    if (state === 'WAITING') return '待出分'
    return '学习中'
  }
  const pending = item.enrollments.filter(e => e.attempts.some(a => !a.publishedAt))
  return `${item.enrollments.length} 人选课 · ${pending.length} 待出分`
}

// 草稿只取允许编辑的字段，不能把课时、试题主键或旧成绩提交给保存接口。
function draft(item) {
  return {
    coverUrl: item?.coverUrl ?? '', category: item?.category ?? '',
    teacherName: item?.teacherName ?? '', institution: item?.institution ?? '',
    leaderName: item?.leaderName ?? '', rules: item?.rules ?? '',
    recommended: !!item?.recommended, passScore: item?.passScore ?? 60,
    lessons: item?.lessons.map(({ chapter, title, url, materialUrl, duration, required }) =>
      ({ chapter, title, url, materialUrl: materialUrl || '', duration, required })) ??
      [{ chapter: '', title: '', url: '', materialUrl: '', duration: null, required: true }],
    questions: item?.questions.map(({ type, prompt, options, answer, points }) =>
      ({ type, prompt, options: [...options], answer, points })) ??
      [{ type: 'SINGLE', prompt: '', options: ['', ''], answer: '', points: 100 }],
  }
}
</script>

<template>
  <ModuleBoard title="在线课程" noun="课程" endpoint="/course/courses" :draft="draft" :records="records"
    :summary="summary" :filter-fn="filterCourse" hours-label="课程时长（小时）">
    <template #fields="{ form, editingId }"><CourseEditor :form="form" :course-id="editingId" /></template>
    <template #filters="{ pending }">
      <div class="course-filters">
        <el-input v-model="categoryFilter" placeholder="按分类筛选" clearable :disabled="pending" />
        <el-input v-model="teacherFilter" placeholder="按教师或机构筛选" clearable :disabled="pending" />
        <select v-if="activeGrant?.roleCode === 'STUDENT'" v-model="statusFilter" class="field" :disabled="pending">
          <option value="">全部学习状态</option>
          <option value="NOT_STARTED">未选课</option>
          <option value="LEARNING">学习中</option>
          <option value="WAITING">待出分</option>
          <option value="PASSED">已结课</option>
        </select>
        <select v-else v-model="statusFilter" class="field" :disabled="pending">
          <option value="">全部状态</option>
          <option value="DRAFT">草稿</option>
          <option value="PENDING">待审批</option>
          <option value="REJECTED">已驳回</option>
          <option value="PUBLISHED">已发布</option>
          <option value="OPEN">已开放</option>
        </select>
      </div>
    </template>
    <template #meta="{ item }">
      <img v-if="item.coverUrl" :src="item.coverUrl" alt="课程封面" class="course-cover" />
      <p class="muted">
        {{ item.className }} · {{ item.hours }} 小时 · 第 {{ item.version }} 版
        <template v-if="item.category"> · 分类：{{ item.category }}</template>
        <template v-if="item.teacherName"> · 授课教师：{{ item.teacherName }}</template>
        <template v-if="item.institution"> · 机构：{{ item.institution }}</template>
        <template v-if="item.leaderName"> · 负责人：{{ item.leaderName }}</template>
        <span v-if="item.recommended" class="badge">推荐课程</span>
      </p>
      <p v-if="item.rules" class="notice">课程规则：{{ item.rules }}</p>
    </template>
    <template #default="{ item, student, owner, act, pending, reload }">
      <p class="muted">{{ item.lessons.length }} 个课时 · 结课考试 {{ item.passScore }} 分及格</p>
      <section v-if="!student && item.status === 'OPEN'" class="module-block">
        <p class="muted">已选课 {{ item.enrollments.length }} 人 · 已获有效证明 {{ item.enrollments.filter(e => e.certificateNo).length }} 份</p>
        <el-button :disabled="pending || !item.enrollments.length" @click="exportCourse(item)">导出学习与成绩</el-button>
      </section>
      <section v-if="!student && item.status === 'OPEN'" class="module-block">
        <h2>开放学校</h2>
        <p class="muted">当前开放：{{ (item.schools || []).map(s => s.name).join('、') || '原开课学校' }}</p>
        <template v-if="activeGrant?.roleCode === 'PLATFORM_ADMIN'">
          <div class="course-schools">
            <label v-for="school in allSchools" :key="school.id">
              <input type="checkbox" :checked="isSelected(item, school.id)" :disabled="pending"
                @change="toggleSchool(item, school.id, $event.target.checked)" /> {{ school.name }}
            </label>
          </div>
          <el-button :disabled="pending" @click="saveSchools(item, reload)">保存开放学校</el-button>
        </template>
      </section>
      <section v-if="item.materials?.length" class="module-block">
        <h2>课程资料</h2>
        <ul>
          <li v-for="file in item.materials" :key="file.id">
            <a :href="`/api/files/${file.id}/download`">{{ file.originalName }}</a>
            <span class="muted">（{{ Math.ceil(file.fileSize / 1024) }} KB）</span>
          </li>
        </ul>
      </section>
      <section v-if="!student && owner && ['DRAFT', 'REJECTED'].includes(item.status)" class="module-block">
        <label>课程资料（最多 5 个，PNG/JPEG/PDF/DOCX/XLSX，单个不超过 10 MB）
          <input class="field" type="file" multiple accept=".png,.jpg,.jpeg,.pdf,.docx,.xlsx"
            :disabled="pending" @change="materialUploads = Array.from($event.target.files || [])" />
        </label>
        <el-button :disabled="pending || !materialUploads.length" @click="uploadMaterials(act)">上传课程资料</el-button>
      </section>
      <div v-if="!student && owner && ['PUBLISHED', 'OPEN'].includes(item.status)" class="module-block">
        <el-button :disabled="pending" @click="act('new-version')">创建新版本草稿</el-button>
        <span class="muted">保留当前版本及学生的学习记录，新版本需重新提交审核。</span>
      </div>
      <div v-if="item.status === 'PUBLISHED'" class="module-buttons">
        <el-button v-if="['PLATFORM_ADMIN', 'SCHOOL_ADMIN'].includes(activeGrant.roleCode)" type="primary"
          :disabled="pending" @click="act('open')">开放给本校学生</el-button>
        <p v-else class="notice">等待学校或平台管理员开放课程。</p>
      </div>
      <CourseStudy v-if="student && item.enrollments.length" :course="item" :pending="pending" :act="act" :reload="reload" />
      <template v-else>
        <h2>章节与课时</h2>
        <div v-for="lesson in item.lessons" :key="lesson.id" class="row">
          <span class="badge">{{ lesson.required ? '必修' : '选修' }}</span>
          <div>{{ lesson.chapter }} · {{ lesson.title }}（{{ lesson.duration }} 秒）
            <a v-if="lesson.url" :href="lesson.url" target="_blank" rel="noopener noreferrer">查看视频</a>
            <a v-if="lesson.materialUrl" :href="lesson.materialUrl" target="_blank" rel="noopener noreferrer">课时资料</a>
          </div>
        </div>
        <div v-if="student" class="module-buttons">
          <span v-if="owner">创建人不能选修本人课程。</span>
          <el-button v-else type="primary" :disabled="pending" @click="act('enroll')">立即选课</el-button>
        </div>
        <CourseGrades v-else :course="item" :act="act" :pending="pending" />
      </template>
    </template>
  </ModuleBoard>
</template>

<style scoped>
.course-filters { display: grid; gap: 6px; margin: 8px 0; }
.course-cover { max-width: 100%; max-height: 220px; border-radius: 10px; object-fit: cover; }
.course-schools { display: flex; flex-wrap: wrap; gap: 8px 16px; margin: 8px 0; }
</style>