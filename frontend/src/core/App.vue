<script setup>
import { useRoute, useRouter } from 'vue-router'
import { ElConfigProvider } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { SwitchButton } from '@element-plus/icons-vue'
import { auth } from './api'
import { activeGrant, canManageDirectory, canManageUsers, identity, setIdentity, useAction } from './session'
import PlatformBrand from './components/PlatformBrand.vue'

const route = useRoute()
const router = useRouter()
const { pending, error, run } = useAction()

function logout() {
  run(async () => {
    await auth.logout()
    setIdentity(null)
    await router.replace('/login')
  })
}
</script>

<template>
  <el-config-provider :locale="zhCn">
    <main v-if="!route.matched.length" class="center" aria-live="polite">正在加载…</main>
    <router-view v-else-if="route.meta.guest" :key="route.name" />
    <template v-else>
      <header class="topbar">
        <div class="container bar-content">
          <platform-brand />
          <nav v-if="identity" aria-label="主导航">
            <template v-if="!identity.mustChangePassword">
              <router-link to="/dashboard">工作台</router-link>
              <router-link to="/notifications">站内消息</router-link>
              <router-link to="/practice-outcomes">成果展示中心</router-link>
              <router-link to="/archive">{{ activeGrant?.roleCode === 'STUDENT' ? '公益档案' : '学生档案' }}</router-link>
              <router-link v-if="activeGrant?.roleCode !== 'STUDENT'" to="/stats">统计分析</router-link>
              <router-link to="/certificates">{{ activeGrant?.roleCode === 'STUDENT' ? '我的证书' : '证书管理' }}</router-link>
              <router-link v-if="activeGrant?.roleCode !== 'STUDENT'" to="/question-bank">题库管理</router-link>
              <router-link v-if="canManageDirectory" to="/orgs">组织架构</router-link>
              <router-link v-if="canManageDirectory" to="/audit">操作日志</router-link>
              <router-link v-if="activeGrant?.roleCode !== 'STUDENT'" to="/directory">
                {{ canManageDirectory ? '人员管理' : '班级名录' }}
              </router-link>
              <router-link v-if="canManageUsers" to="/users">账号安全</router-link>
              <router-link to="/profile">我的身份</router-link>
            </template>
            <router-link v-else to="/password">修改密码</router-link>
            <router-link to="/status">系统状态</router-link>
          </nav>
          <p v-if="identity && activeGrant && !identity.mustChangePassword" class="who">
            <strong :title="identity.realName">{{ identity.realName }}</strong>
            {{ activeGrant.roleName }}
          </p>
          <el-button v-if="identity" text :loading="pending" :icon="SwitchButton" @click="logout">
            退出登录
          </el-button>
          <router-link v-else to="/login">账号登录</router-link>
        </div>
      </header>
      <main class="container content">
        <p v-if="error" role="alert" class="error">{{ error }}</p>
        <router-view v-if="identity || route.name === 'status'" :key="identity?.activeGrantId" />
      </main>
    </template>
  </el-config-provider>
</template>

<style scoped>
.bar-content {
  display: flex;
  align-items: center;
  gap: 12px 20px;
  min-height: 72px;
  flex-wrap: wrap;
  padding: 8px 0;
}
.who { margin-left: auto; text-align: right; color: var(--subtle); font-size: 13px; }
.who strong { display: block; max-width: 120px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; color: var(--ink); font-size: 15px; }
nav { display: flex; flex-wrap: wrap; gap: 4px; }
nav a, .bar-content > a { padding: 8px 11px; border-radius: 999px; }
nav a:hover { background: #f3f8f7; text-decoration: none; }
nav a.router-link-active { background: #e6f4f1; font-weight: 700; }
.bar-content > a { margin-left: auto; }
@media (max-width: 1060px) {
  .bar-content { gap: 6px 12px; justify-content: space-between; }
  nav { order: 3; width: 100%; }
}
@media (max-width: 600px) {
  .who { display: none; }
  nav a { padding: 6px 9px; font-size: 14px; }
}
</style>
