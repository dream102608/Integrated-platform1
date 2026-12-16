<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { Lock, User, Odometer } from '@element-plus/icons-vue'
import PlatformBrand from '../components/PlatformBrand.vue'
import { auth } from '../api'
import { identity, useAction } from '../session'

const router = useRouter()
const account = ref('')
const password = ref('')
const { pending, error, run } = useAction()

function login() {
  if (!account.value.trim() || password.value === '') {
    error.value = '请输入账号和密码'
    return
  }
  run(async () => {
    identity.value = await auth.login(account.value.trim(), password.value)
    password.value = ''
    await router.replace(identity.value.mustChangePassword ? '/password' : '/dashboard')
  })
}
</script>

<template>
  <main class="center login">
    <div class="login-card panel">
      <div class="campus"><platform-brand /></div>
      <form @submit.prevent="login">
        <h1>账号登录</h1>
        <label for="account">账号</label>
        <el-input id="account" v-model="account" size="large" :prefix-icon="User" autocomplete="username"
          placeholder="请输入用户名或手机号" clearable />
        <label for="password">密码</label>
        <el-input id="password" v-model="password" type="password" size="large" :prefix-icon="Lock"
          autocomplete="current-password" placeholder="请输入密码" show-password />
        <p v-if="error" role="alert" class="error">{{ error }}</p>
        <el-button type="primary" size="large" native-type="submit" :loading="pending">登录</el-button>
        <router-link to="/status" class="status-link"><Odometer aria-hidden="true" />系统状态</router-link>
      </form>
    </div>
  </main>
</template>

<style scoped>
.login {
  padding: 28px;
  background: radial-gradient(ellipse at 20% 100%, #dcece9, transparent 70%), #f5f7f5;
}
.login-card {
  width: min(960px, 100%);
  display: grid;
  grid-template-columns: 1fr 1fr;
  border: none;
  box-shadow: 0 16px 60px #164b461a;
  overflow: hidden;
  padding: 0;
}
.campus {
  min-height: 510px;
  background: #d6ede9 url('../assets/campus.svg') center bottom / cover;
  padding: 40px;
}
form { padding: 48px clamp(32px, 5vw, 68px); align-self: center; }
h1 { margin-bottom: 32px; }
.el-button { width: 100%; margin-top: 30px; font-size: 16px; height: 44px; }
.status-link { display: flex; align-items: center; gap: 6px; margin: 28px auto 0; width: fit-content; }
.status-link svg { width: 17px; }
@media (max-width: 760px) {
  .login { padding: 16px; }
  .login-card { grid-template-columns: 1fr; max-width: 440px; }
  .campus { min-height: 136px; padding: 18px 24px; background-position: center 39%; }
  form { padding: 28px 24px; }
  h1 { margin-bottom: 18px; }
}
</style>
