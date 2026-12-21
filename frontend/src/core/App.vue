<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElConfigProvider } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { Monitor, SwitchButton } from '@element-plus/icons-vue'
import { auth } from './api'
import { activeGrant, canManageDirectory, canManageUsers, identity, setIdentity, useAction } from './session'
import PlatformBrand from './components/PlatformBrand.vue'

const route = useRoute()
const router = useRouter()
const { pending, error, run } = useAction()

const roleCaption = computed(() => {
  if (!activeGrant.value || !identity.value) return ''
  return identity.value.realName === activeGrant.value.roleName
    ? activeGrant.value.orgName
    : activeGrant.value.roleName
})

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
          <router-link :to="identity?.mustChangePassword ? '/password' : '/dashboard'" class="brand-link">
            <platform-brand />
          </router-link>
          <nav v-if="identity" aria-label="主导航" class="nav-pill">
            <template v-if="!identity.mustChangePassword">
              <router-link to="/dashboard">工作台</router-link>
              <router-link v-if="canManageDirectory" to="/orgs">组织架构</router-link>
              <router-link v-if="activeGrant?.roleCode !== 'STUDENT'" to="/directory">
                {{ canManageDirectory ? '人员管理' : '班级名录' }}
              </router-link>
              <router-link v-if="canManageUsers" to="/users">账号安全</router-link>
              <router-link to="/profile">我的身份</router-link>
            </template>
            <router-link v-else to="/password">修改密码</router-link>
          </nav>
          <div v-if="identity" class="user-zone">
            <router-link to="/status" class="status-link">
              <Monitor aria-hidden="true" />
              <span>服务状态</span>
            </router-link>
            <router-link v-if="activeGrant && !identity.mustChangePassword" to="/profile" class="who-chip">
              <span class="who-avatar" aria-hidden="true">{{ identity.realName?.slice(0, 1) || '用' }}</span>
              <span class="who-meta">
                <strong :title="identity.realName">{{ identity.realName }}</strong>
                <small>{{ roleCaption }}</small>
              </span>
            </router-link>
            <el-button text class="logout-btn" :loading="pending" :icon="SwitchButton" @click="logout">
              退出登录
            </el-button>
          </div>
          <router-link v-else to="/login" class="login-link">账号登录</router-link>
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
  gap: 12px 18px;
  min-height: 70px;
  flex-wrap: wrap;
  padding: 8px 0;
}
.brand-link:hover { text-decoration: none; }
.nav-pill {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  padding: 4px;
  background: var(--sage-soft);
  border-radius: 999px;
  border: 1px solid #d9e7e0;
}
.nav-pill a {
  padding: 6px 14px;
  border-radius: 999px;
  color: #324d46;
  font-size: 14px;
  font-weight: 550;
  transition: background-color .18s ease, color .18s ease;
}
.nav-pill a:hover { background: #ffffffcc; color: var(--ink); text-decoration: none; }
.nav-pill a.router-link-active {
  background: var(--el-color-primary);
  color: #ffffff;
  font-weight: 650;
  box-shadow: 0 3px 10px -2px #1d6f5d52;
}
.user-zone {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 8px;
}
.status-link {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 10px;
  border-radius: 999px;
  font-size: 12.5px;
  font-weight: 550;
  color: var(--subtle);
  border: 1px solid transparent;
  transition: background-color .16s ease, color .16s ease, border-color .16s ease;
}
.status-link svg { width: 15px; }
.status-link:hover,
.status-link.router-link-active {
  background: #ffffff;
  border-color: var(--line);
  color: var(--el-color-primary);
  text-decoration: none;
}
.who-chip {
  display: inline-flex;
  align-items: center;
  gap: 9px;
  padding: 4px 12px 4px 5px;
  border-radius: 999px;
  background: #ffffff;
  border: 1px solid #dae6e0;
  color: var(--ink);
  transition: border-color .16s ease;
}
.who-chip:hover { border-color: var(--el-color-primary); text-decoration: none; }
.who-avatar {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  background: linear-gradient(135deg, #1d6f5d, #3b9682);
  color: #ffffff;
  font-size: 13px;
  font-weight: 700;
  flex-shrink: 0;
}
.who-meta { display: flex; flex-direction: column; line-height: 1.15; }
.who-meta strong {
  max-width: 112px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 13.5px;
}
.who-meta small { color: var(--subtle); font-size: 11.5px; }
.logout-btn { color: var(--subtle); padding-inline: 10px; }
.logout-btn:hover { color: var(--accent-deep); }
.login-link {
  margin-left: auto;
  padding: 7px 16px;
  border-radius: 999px;
  background: var(--el-color-primary);
  color: #ffffff;
  font-weight: 600;
}
.login-link:hover { text-decoration: none; background: #145345; }

@media (max-width: 1080px) {
  .bar-content { gap: 8px 12px; }
  .nav-pill { order: 3; width: 100%; border-radius: 14px; }
}
@media (max-width: 600px) {
  .who-chip { display: none; }
  .status-link span { display: none; }
  .nav-pill a { padding: 6px 10px; font-size: 13.5px; }
}
</style>
