import { createRouter, createWebHistory } from 'vue-router'
import { ElMessage } from 'element-plus'
import { canManageUsers, identity, restoreSession } from './session'
import LoginPage from './pages/LoginPage.vue'
import StatusPage from './pages/StatusPage.vue'
import ProfilePage from './pages/ProfilePage.vue'
import PasswordPage from './pages/PasswordPage.vue'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', name: 'login', component: LoginPage, meta: { title: '账号登录' } },
    { path: '/status', name: 'status', component: StatusPage, meta: { title: '系统状态' } },
    { path: '/profile', name: 'profile', component: ProfilePage, meta: { title: '我的身份' } },
    { path: '/password', name: 'password', component: PasswordPage, meta: { title: '修改密码' } },
    { path: '/users', name: 'users', component: () => import('./pages/UsersPage.vue'), meta: { title: '账号管理' } },
    { path: '/:pathMatch(.*)*', redirect: '/profile' },
  ],
})

router.beforeEach(async to => {
  if (identity.value === undefined) await restoreSession()
  if (to.name === 'status') return
  if (!identity.value) return to.name === 'login' || '/login'
  if (identity.value.mustChangePassword) return to.name === 'password' || '/password'
  if (to.name === 'login') return '/profile'
  if (to.name === 'users' && !canManageUsers.value) {
    ElMessage.warning('当前身份无权管理账号')
    return '/profile'
  }
})

router.afterEach(to => {
  document.title = to.meta.title ? `${to.meta.title} · 一体化教学平台` : '一体化教学平台'
})

export default router
