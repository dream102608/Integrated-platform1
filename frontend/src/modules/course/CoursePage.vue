<script setup>
import ModuleBoard from '../../core/components/ModuleBoard.vue'
import { activeGrant } from '../../core/session'
import CourseEditor from './CourseEditor.vue'
import CourseStudy from './CourseStudy.vue'
import CourseGrades from './CourseGrades.vue'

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
    lessons: item?.lessons.map(({ chapter, title, url, duration, required }) =>
      ({ chapter, title, url, duration, required })) ?? [{ chapter: '', title: '', url: '', duration: null, required: true }],
    questions: item?.questions.map(({ type, prompt, options, answer, points }) =>
      ({ type, prompt, options: [...options], answer, points })) ??
      [{ type: 'SINGLE', prompt: '', options: ['', ''], answer: '', points: 100 }],
  }
}
</script>

<template>
  <ModuleBoard title="在线课程" noun="课程" endpoint="/course/courses" :draft="draft" :records="records" :summary="summary">
    <template #fields="{ form }"><CourseEditor :form="form" /></template>
    <template #default="{ item, student, owner, act, pending, reload }">
      <p class="muted">{{ item.lessons.length }} 个课时 · 结课考试 {{ item.passScore }} 分及格</p>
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
