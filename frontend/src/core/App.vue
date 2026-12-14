<script setup>
import { useRoute, useRouter } from 'vue-router'
import { ElConfigProvider } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { SwitchButton } from '@element-plus/icons-vue'
import { auth } from './api'
import { activeGrant, canManageUsers, identity, useAction } from './session'
import PlatformBrand from './components/PlatformBrand.vue'

const route = useRoute()
const router = useRouter()
const { pending, error, run } = useAction()

function logout() {
  run(async () => {
    await auth.logout()
    identity.value = null
    await router.replace('/login')
  })
}
</script>

<template>
  <el-config-provider :locale="zhCn">
    <main v-if="!route.name" class="center" aria-live="polite">正在加载…</main>
    <router-view v-else-if="route.name === 'login'" />
    <template v-else>
      <header class="topbar">
        <div class="container bar-content">
          <platform-brand />
          <p v-if="identity && activeGrant && !identity.mustChangePassword" class="who">
            {{ identity.realName }} · {{ activeGrant.roleName }}
          </p>
          <nav v-if="identity" aria-label="主导航">
            <template v-if="!identity.mustChangePassword">
              <router-link to="/profile">我的身份</router-link>
              <router-link v-if="canManageUsers" to="/users">账号管理</router-link>
            </template>
            <router-link v-else to="/password">修改密码</router-link>
            <router-link to="/status">系统状态</router-link>
          </nav>
          <el-button v-if="identity" text :loading="pending" :icon="SwitchButton" @click="logout">
            退出登录
          </el-button>
          <router-link v-else to="/login">账号登录</router-link>
        </div>
      </header>
      <main class="container content">
        <p v-if="error" role="alert" class="error">{{ error }}</p>
        <router-view v-if="identity || route.name === 'status'" />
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
.who { margin: 0; color: var(--subtle); font-size: 14px; }
nav { display: flex; flex-wrap: wrap; gap: 4px; margin-left: auto; }
nav a, .bar-content > a { padding: 8px 12px; border-radius: 999px; }
nav a.router-link-active { background: #e6f4f1; font-weight: 700; }
.bar-content > a { margin-left: auto; }
@media (max-width: 640px) {
  nav { order: 3; width: 100%; margin-left: 0; }
}
</style>
