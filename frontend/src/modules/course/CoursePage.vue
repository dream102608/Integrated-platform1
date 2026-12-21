<script setup>
import { ref } from 'vue'
import ModuleBoard from '../../core/components/ModuleBoard.vue'
import { activeGrant } from '../../core/session'
import CourseEditor from './CourseEditor.vue'
import CourseStudy from './CourseStudy.vue'
import CourseGrades from './CourseGrades.vue'

const materialUploads = ref([])

async function uploadMaterials(act) {
  const data = new FormData()
  for (const file of materialUploads.value) data.append('uploads', file)
  if (await act('materials', data)) materialUploads.value = []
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
    const enrollment = item.enrollments[0]
    if (!enrollment) return '未选课'
    if (enrollment.certificateNo) return '已结课'
    return enrollment.attempts.length && !enrollment.attempts[0].publishedAt ? '待出分' : '学习中'
  }
  const pending = item.enrollments.filter(e => e.attempts.some(a => !a.publishedAt))
  return `${item.enrollments.length} 人选课 · ${pending.length} 待出分`
}

// 草稿只取允许编辑的字段，不能把课时、试题主键或旧成绩提交给保存接口。
function draft(item) {
  return {
    passScore: item?.passScore ?? 60,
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
  <ModuleBoard title="在线课程" noun="课程" endpoint="/course/courses" :draft="draft" :records="records" :summary="summary">
    <template #fields="{ form, editingId }"><CourseEditor :form="form" :course-id="editingId" /></template>
    <template #default="{ item, student, owner, act, pending, reload }">
      <p class="muted">{{ item.lessons.length }} 个课时 · 结课考试 {{ item.passScore }} 分及格</p>
      <section v-if="!student && item.status === 'OPEN'" class="module-block">
        <p class="muted">已选课 {{ item.enrollments.length }} 人 · 已获有效证明 {{ item.enrollments.filter(e => e.certificateNo).length }} 份</p>
        <el-button :disabled="pending || !item.enrollments.length" @click="exportCourse(item)">导出学习与成绩</el-button>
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
