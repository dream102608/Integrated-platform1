import { createRouter, createWebHistory } from 'vue-router'
import { ElMessage } from 'element-plus'
import { activeGrant, canManageDirectory, canManageUsers, identity, restoreSession, syncOtherTabs } from './session'
import { moduleRoutes } from './modules'
import { getDashboard } from './api'
import LoginPage from './pages/LoginPage.vue'
import StatusPage from './pages/StatusPage.vue'
import ProfilePage from './pages/ProfilePage.vue'
import PasswordPage from './pages/PasswordPage.vue'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', name: 'login', component: LoginPage, meta: { title: '账号登录', guest: true } },
    { path: '/register', name: 'register', component: LoginPage, props: { registering: true },
      meta: { title: '学生注册', guest: true } },
    { path: '/status', name: 'status', component: StatusPage, meta: { title: '系统状态' } },
    { path: '/profile', name: 'profile', component: ProfilePage, meta: { title: '我的身份' } },
    { path: '/password', name: 'password', component: PasswordPage, meta: { title: '修改密码' } },
    { path: '/dashboard', name: 'dashboard', component: () => import('./pages/DashboardPage.vue'), meta: { title: '工作台' } },
    { path: '/orgs', name: 'orgs', component: () => import('./pages/OrgsPage.vue'), meta: { title: '组织架构' } },
    { path: '/directory', name: 'directory', component: () => import('./pages/DirectoryPage.vue'), meta: { title: '人员名录' } },
    { path: '/users', name: 'users', component: () => import('./pages/UsersPage.vue'), meta: { title: '账号安全' } },
    { path: '/audit', name: 'audit', component: () => import('./pages/AuditPage.vue'), meta: { title: '操作日志' } },
    { path: '/notifications', name: 'notifications', component: () => import('./pages/NotificationsPage.vue'), meta: { title: '站内消息' } },
    { path: '/archive', name: 'archive', component: () => import('./pages/ArchivePage.vue'), meta: { title: '公益档案' } },
    { path: '/stats', name: 'stats', component: () => import('./pages/StatsPage.vue'), meta: { title: '统计分析' } },
    { path: '/certificates', name: 'certificates', component: () => import('./pages/CertificatesPage.vue'), meta: { title: '证书管理' } },
    { path: '/practice-outcomes', name: 'practice-outcomes', component: () => import('./pages/OutcomesPage.vue'), meta: { title: '成果展示中心' } },
    ...moduleRoutes,
    { path: '/:pathMatch(.*)*', redirect: '/dashboard' },
  ],
  scrollBehavior: () => ({ top: 0 }),
})

syncOtherTabs(router)

router.beforeEach(async to => {
  // 初次加载和登录后的受保护导航向服务器核对身份，避免沿用已停用的账号或已撤销的角色。
  if (identity.value === undefined || (identity.value && to.name !== 'status')) await restoreSession()
  if (to.name === 'status') return
  if (!identity.value) return to.meta.guest || '/login'
  if (identity.value.mustChangePassword) return to.name === 'password' || '/password'
  if (to.meta.guest) return '/dashboard'
  // 书签直达也要核对后端实际注册的入口，避免只关后端时仍展示可操作的页面。
  if (to.meta.moduleId) {
    try {
      const dashboard = await getDashboard()
      if (!dashboard.modules.includes(to.meta.moduleId)) {
        ElMessage.warning('该模块未启用或当前身份无权访问')
        return '/dashboard'
      }
    } catch (error) {
      ElMessage.error(error.message)
      if (error.status === 401) {
        identity.value = null
        return '/login'
      }
      return '/dashboard'
    }
  }
  // 名录按当前授权限域，五类身份均可查；组织维护和账号安全有不同的准入条件。
  if (to.name === 'orgs' && !canManageDirectory.value) {
    ElMessage.warning('当前身份无权维护组织')
    return '/dashboard'
  }
  if (to.name === 'users' && !canManageUsers.value) {
    ElMessage.warning('当前身份无权管理账号')
    return '/dashboard'
  }
  if (to.name === 'audit' && !canManageDirectory.value) {
    ElMessage.warning('当前身份无权查询操作日志')
    return '/dashboard'
  }
  if (to.name === 'stats' && activeGrant.value?.roleCode === 'STUDENT') {
    ElMessage.warning('学生身份请查看本人公益档案')
    return '/archive'
  }
  if (to.name === 'question-bank' && activeGrant.value?.roleCode === 'STUDENT') {
    ElMessage.warning('当前身份不能维护题库')
    return '/course'
  }
})

router.afterEach(to => {
  document.title = to.meta.title ? `${to.meta.title} · 一体化教学平台` : '一体化教学平台'
})

export default router
