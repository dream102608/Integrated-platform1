export default [
  { path: '/course', name: 'course', meta: { title: '在线课程' }, component: () => import('./CoursePage.vue') },
  { path: '/question-bank', name: 'question-bank', meta: { title: '题库管理' },
    component: () => import('./QuestionBankPage.vue') },
]