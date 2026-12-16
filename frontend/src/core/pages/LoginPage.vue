<script setup>
import { ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Key, Lock, Postcard, User } from '@element-plus/icons-vue'
import PlatformBrand from '../components/PlatformBrand.vue'
import { auth } from '../api'
import { passwordError, setIdentity, useAction } from '../session'

const props = defineProps({ registering: Boolean })
const router = useRouter()
const account = ref('')
const password = ref('')
const confirmation = ref('')
const inviteCode = ref('')
const studentNo = ref('')
const { pending, error, run } = useAction()

// 登录和注册路由可能复用同一组件。切换时清空所有输入，不能把注册资料带到登录页。
function clearForm() {
  account.value = ''
  password.value = ''
  confirmation.value = ''
  inviteCode.value = ''
  studentNo.value = ''
  error.value = ''
}
watch(() => props.registering, clearForm)

function login() {
  if (!account.value.trim() || password.value === '') {
    error.value = '请输入账号和密码'
    return
  }
  run(async () => {
    const data = await auth.login(account.value.trim(), password.value)
    password.value = ''
    setIdentity(data)
    await router.replace(data.mustChangePassword ? '/password' : '/dashboard')
  })
}

function registrationError() {
  if (!/^[a-f0-9]{32}$/i.test(inviteCode.value.trim())) return '请输入 32 位邀请码（数字或字母 A–F）'
  if (!studentNo.value.trim() || [...studentNo.value.trim()].length > 64) return '学号须为 1–64 个字符'
  const realName = account.value.trim()
  if (!realName || [...realName].length > 50 || /^\d{11}$/.test(realName)) {
    return '姓名不能为空，最长 50 个字符，且不能为 11 位纯数字'
  }
  return passwordError(password.value, '密码') || (password.value !== confirmation.value ? '两次输入的密码不一致' : '')
}

function register() {
  error.value = registrationError()
  if (error.value) return
  run(async () => {
    // 学号必须与邀请一致。学生填写的姓名同时作为登录账号，确认密码只在本地比对。
    await auth.register({
      inviteCode: inviteCode.value.trim(), studentNo: studentNo.value.trim(),
      realName: account.value.trim(), password: password.value,
    })
    clearForm()
    await router.replace('/login')
    ElMessage.success('注册成功，请使用姓名和密码登录')
  })
}
</script>

<template>
  <main class="center login">
    <div class="login-card panel">
      <div class="campus"><platform-brand /></div>
      <form :key="registering" :class="{ registering }" @submit.prevent="registering ? register() : login()">
        <h1>{{ registering ? '学生注册' : '账号登录' }}</h1>
        <template v-if="registering">
          <p class="muted">请向管理员领取邀请码，使用本人学号注册。</p>
          <label for="invite-code">邀请码</label>
          <el-input id="invite-code" v-model="inviteCode" size="large" :prefix-icon="Key" autocomplete="off"
            :disabled="pending" placeholder="请粘贴 32 位邀请码" clearable />
          <label for="student-no">学号</label>
          <el-input id="student-no" v-model="studentNo" size="large" :prefix-icon="Postcard" autocomplete="off"
            :disabled="pending" placeholder="请输入管理员登记的学号" clearable />
          <label for="real-name">姓名</label>
          <el-input id="real-name" v-model="account" size="large" :prefix-icon="User" autocomplete="name"
            :disabled="pending" placeholder="不能为空，最长 50 个字符" clearable />
        </template>
        <template v-else>
          <label for="account">账号</label>
          <el-input id="account" v-model="account" size="large" :prefix-icon="User" autocomplete="username"
            :disabled="pending" placeholder="请输入姓名、用户名或手机号" clearable />
        </template>
        <label for="password">密码</label>
        <el-input id="password" v-model="password" type="password" size="large" :prefix-icon="Lock"
          :disabled="pending" :autocomplete="registering ? 'new-password' : 'current-password'"
          :placeholder="registering ? '8–64 个字符，最多 72 字节' : '请输入密码'" show-password />
        <template v-if="registering">
          <label for="confirmation">确认密码</label>
          <el-input id="confirmation" v-model="confirmation" type="password" size="large" :prefix-icon="Lock"
            :disabled="pending" autocomplete="new-password" placeholder="请再次输入密码" show-password />
        </template>
        <p v-if="error" role="alert" class="error">{{ error }}</p>
        <el-button type="primary" size="large" native-type="submit" :loading="pending">
          {{ registering ? '注册' : '登录' }}
        </el-button>
        <div class="links">
          <router-link v-if="registering" to="/login">返回登录</router-link>
          <router-link v-else to="/register">学生注册</router-link>
        </div>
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
form { padding: 48px clamp(32px, 5vw, 68px); align-self: center; min-width: 0; }
h1 { margin-bottom: 32px; }
.registering { padding-block: 28px; }
.registering h1 { margin-bottom: 4px; }
.registering label { margin: 12px 0 4px; }
.registering .el-button { margin-top: 20px; }
.el-button { width: 100%; margin-top: 30px; font-size: 16px; height: 44px; }
.links { display: flex; justify-content: flex-end; margin-top: 18px; }
@media (max-width: 760px) {
  .login { padding: 16px; }
  .login-card { grid-template-columns: minmax(0, 1fr); max-width: 440px; }
  .campus { min-height: 136px; padding: 18px 24px; background-position: center 39%; }
  form { padding: 28px 24px; }
  h1 { margin-bottom: 18px; }
}
</style>
