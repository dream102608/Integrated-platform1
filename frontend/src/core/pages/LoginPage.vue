<script setup>
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Iphone, Key, Lock, Message, Postcard, User } from '@element-plus/icons-vue'
import PlatformBrand from '../components/PlatformBrand.vue'
import campusHero from '../assets/campus-hero.jpg'
import { auth } from '../api'
import { passwordError, setIdentity, useAction } from '../session'

const props = defineProps({ registering: Boolean })
const router = useRouter()
const account = ref('')
const password = ref('')
const confirmation = ref('')
const inviteCode = ref('')
const studentNo = ref('')
const smsMode = ref(false)
const mobile = ref('')
const smsCode = ref('')
const { pending, error, run } = useAction()
// 三种形态（密码登录/验证码登录/注册）切换时重挂表单，避免输入和自动填充互相串。
const formKey = computed(() => (props.registering ? 'register' : smsMode.value ? 'sms' : 'password'))

// 登录和注册路由可能复用同一组件。切换时清空所有输入，不能把注册资料带到登录页。
function clearForm() {
  account.value = ''
  password.value = ''
  confirmation.value = ''
  inviteCode.value = ''
  studentNo.value = ''
  mobile.value = ''
  smsCode.value = ''
  error.value = ''
}
watch([() => props.registering, smsMode], clearForm)

function afterLogin(data) {
  password.value = ''
  smsCode.value = ''
  setIdentity(data)
  // 验证码登录与密码登录遵守同一规则：使用初始/重置密码或首次验证码登录仍须改密。
  return router.replace(data.mustChangePassword ? '/password' : '/dashboard')
}

function login() {
  if (!account.value.trim() || password.value === '') {
    error.value = '请输入账号和密码'
    return
  }
  run(async () => {
    const data = await auth.login(account.value.trim(), password.value)
    await afterLogin(data)
  })
}

// 验证码入口只对已登记手机号生效（FR-01）。发送失败时后端返回明确原因，不自动注册。
function sendCode() {
  if (!/^\d{11}$/.test(mobile.value.trim())) {
    error.value = '请输入 11 位手机号'
    return
  }
  run(async () => {
    await auth.smsCode(mobile.value.trim())
    ElMessage.success('验证码已发送：实训测试码 123456（后端控制台同步输出）')
  })
}

function smsSubmit() {
  if (!/^\d{11}$/.test(mobile.value.trim())) {
    error.value = '请输入 11 位手机号'
    return
  }
  if (!smsCode.value.trim()) {
    error.value = '请输入验证码'
    return
  }
  run(async () => {
    const data = await auth.smsLogin(mobile.value.trim(), smsCode.value.trim())
    await afterLogin(data)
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
      <div class="campus" :style="{ '--hero-img': `url(${campusHero})` }">
        <div class="campus-head">
          <platform-brand />
          <p class="campus-tag">实践记录成长 · 课程点亮学分</p>
        </div>
        <p class="campus-caption" aria-hidden="true">公益实践时长认证 · 在线课程考核发证</p>
      </div>
      <form :key="formKey" :class="{ registering }"
        @submit.prevent="registering ? register() : smsMode ? smsSubmit() : login()">
        <div class="form-head">
          <h1>{{ registering ? '学生注册' : '欢迎回来' }}</h1>
          <p class="subtitle">
            {{ registering ? '凭班级邀请码激活账号，开启校园实践与课程学习' : '登录一体化教学平台，查看待办与成长档案' }}
          </p>
        </div>
        <div v-if="!registering" class="mode-tabs" role="tablist" aria-label="登录方式">
          <button type="button" role="tab" :aria-selected="!smsMode" :class="{ active: !smsMode }"
            @click="smsMode = false">密码登录</button>
          <button type="button" role="tab" :aria-selected="smsMode" :class="{ active: smsMode }"
            @click="smsMode = true">验证码登录</button>
        </div>
        <template v-if="registering">
          <label for="invite-code">邀请码</label>
          <el-input id="invite-code" v-model="inviteCode" size="large" :prefix-icon="Key" autocomplete="off"
            :disabled="pending" placeholder="请粘贴 32 位邀请码" clearable />
          <label for="student-no">学号</label>
          <el-input id="student-no" v-model="studentNo" size="large" :prefix-icon="Postcard" autocomplete="off"
            :disabled="pending" placeholder="请输入管理员登记的学号" clearable />
          <label for="real-name">姓名 <span class="label-hint">（用作登录账号，限 50 字内）</span></label>
          <el-input id="real-name" v-model="account" size="large" :prefix-icon="User" autocomplete="name"
            :disabled="pending" placeholder="请输入真实姓名" clearable />
        </template>
        <template v-else-if="smsMode">
          <p class="sms-hint">验证码仅对已登记的手机号生效，不会自动注册新账号。</p>
          <label for="sms-mobile">手机号</label>
          <el-input id="sms-mobile" v-model="mobile" size="large" :prefix-icon="Iphone" autocomplete="tel"
            :disabled="pending" placeholder="请输入已登记的手机号" maxlength="11" clearable />
          <label for="sms-code">验证码</label>
          <div class="code-row">
            <el-input id="sms-code" v-model="smsCode" size="large" :prefix-icon="Message"
              autocomplete="one-time-code" :disabled="pending" placeholder="请输入 6 位验证码" maxlength="6" clearable />
            <el-button :disabled="pending" class="code-btn" @click="sendCode">获取验证码</el-button>
          </div>
        </template>
        <template v-else>
          <label for="account">账号</label>
          <el-input id="account" v-model="account" size="large" :prefix-icon="User" autocomplete="username"
            :disabled="pending" placeholder="请输入姓名、用户名或手机号" clearable />
        </template>
        <template v-if="registering || !smsMode">
          <label for="password">
            密码 <span v-if="registering" class="label-hint">（8–64 位，建议含字母与数字）</span>
          </label>
          <el-input id="password" v-model="password" type="password" size="large" :prefix-icon="Lock"
            :disabled="pending" :autocomplete="registering ? 'new-password' : 'current-password'"
            :placeholder="registering ? '请设置登录密码' : '请输入密码'" show-password />
        </template>
        <template v-if="registering">
          <label for="confirmation">确认密码</label>
          <el-input id="confirmation" v-model="confirmation" type="password" size="large" :prefix-icon="Lock"
            :disabled="pending" autocomplete="new-password" placeholder="请再次输入密码" show-password />
        </template>
        <p v-if="error" role="alert" class="error">{{ error }}</p>
        <el-button type="primary" size="large" native-type="submit" class="submit-btn" :loading="pending">
          {{ registering ? '完成注册' : '进入平台' }}
        </el-button>
        <div class="links">
          <span class="muted">{{ registering ? '已有激活账号？' : '首次入校同学？' }}</span>
          <router-link v-if="registering" to="/login">返回登录</router-link>
          <router-link v-else to="/register">使用邀请码注册</router-link>
        </div>
      </form>
    </div>
  </main>
</template>

<style scoped>
.login {
  padding: 28px;
  background:
    radial-gradient(circle at 12% 18%, #dceee7 0%, transparent 46%),
    radial-gradient(circle at 88% 82%, #fce7db 0%, transparent 42%),
    #f6f8f4;
}
.login-card {
  width: min(1020px, 100%);
  display: grid;
  grid-template-columns: 1.06fr 1fr;
  border: 1px solid #d9e5df;
  border-radius: 26px;
  box-shadow: 0 24px 64px -20px #123e3529;
  overflow: hidden;
  padding: 0;
  background: #ffffff;
}
.campus {
  position: relative;
  min-height: 576px;
  background-color: #dfeee8;
  background-image: var(--hero-img);
  background-position: center bottom;
  background-size: cover;
  background-repeat: no-repeat;
  padding: 26px 28px;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
}
.campus-head {
  width: fit-content;
  max-width: 100%;
  display: flex;
  flex-direction: column;
  gap: 5px;
  align-items: flex-start;
  padding: 10px 16px;
  border-radius: 16px;
  background: rgb(255 255 255 / 92%);
  border: 1px solid rgb(255 255 255 / 90%);
  box-shadow: 0 8px 20px -10px #123e3526;
}
.campus-tag {
  color: #46605a;
  font-size: 12.5px;
  font-weight: 600;
  letter-spacing: .04em;
  padding-left: 49px;
}
.campus-caption {
  width: fit-content;
  padding: 6px 14px;
  border-radius: 10px;
  background: rgb(255 255 255 / 88%);
  color: #20413a;
  font-size: 12.5px;
  font-weight: 600;
  letter-spacing: .03em;
  box-shadow: 0 4px 12px #123e351c;
}

form {
  padding: 42px clamp(28px, 4.5vw, 56px);
  align-self: center;
  min-width: 0;
}
.form-head { margin-bottom: 22px; }
h1 { margin-bottom: 6px; font-size: 26px; color: var(--ink); }
.subtitle { color: var(--subtle); font-size: 14px; line-height: 1.5; }
.label-hint { font-weight: 450; font-size: 12.5px; color: var(--subtle); }
.sms-hint {
  margin: 0 0 4px;
  padding: 9px 12px;
  border-radius: 10px;
  background: var(--sage-soft);
  color: #36524b;
  font-size: 13px;
}
.mode-tabs {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 4px;
  padding: 4px;
  margin-bottom: 18px;
  background: #edf3f0;
  border-radius: 12px;
}
.mode-tabs button {
  appearance: none;
  border: none;
  background: transparent;
  padding: 8px 10px;
  border-radius: 9px;
  font-size: 14px;
  font-weight: 550;
  color: var(--subtle);
  cursor: pointer;
  transition: background-color .18s ease, color .18s ease, box-shadow .18s ease;
}
.mode-tabs button.active {
  background: #ffffff;
  color: var(--el-color-primary);
  font-weight: 650;
  box-shadow: 0 2px 8px #123e3518;
}
.code-row { display: flex; gap: 10px; }
.code-row .el-input { flex: 1; }
.code-btn { width: auto; margin-top: 0; height: 40px; padding: 0 16px; font-size: 13.5px; border-radius: 10px; }
.registering { padding-block: 26px; }
.registering .form-head { margin-bottom: 12px; }
.registering label { margin: 11px 0 5px; }
.registering .submit-btn { margin-top: 20px; }
.submit-btn {
  width: 100%;
  margin-top: 24px;
  font-size: 15.5px;
  font-weight: 650;
  height: 44px;
  border-radius: 12px;
  --el-button-bg-color: #1d6f5d;
  --el-button-border-color: #1d6f5d;
  --el-button-hover-bg-color: #165b4c;
  --el-button-hover-border-color: #165b4c;
  --el-button-active-bg-color: #124b3e;
  --el-button-active-border-color: #124b3e;
}
.links {
  display: flex;
  justify-content: center;
  align-items: center;
  gap: 6px;
  margin-top: 20px;
  font-size: 14px;
}
.links a { font-weight: 650; color: var(--accent-deep); }

form :deep(.el-input__wrapper) {
  border-radius: 10px;
  box-shadow: 0 0 0 1px #d7e3dd inset;
}
form :deep(.el-input__wrapper.is-focus) {
  box-shadow: 0 0 0 2px var(--el-color-primary) inset;
}

@media (max-width: 820px) {
  .login { padding: 14px; }
  .login-card { grid-template-columns: minmax(0, 1fr); max-width: 460px; border-radius: 22px; }
  /* 窄屏聚焦插画顶部建筑与树冠区域，保留校园画报质感且不裁切人物。 */
  .campus {
    min-height: 146px;
    padding: 18px 20px;
    background-image:
      linear-gradient(180deg, rgb(255 255 255 / 45%) 0%, rgb(255 255 255 / 12%) 100%),
      var(--hero-img);
    background-position: center 14%;
    background-size: cover;
    border-bottom: 1px solid #dfeae4;
  }
  .campus-head {
    padding: 8px 13px;
    border-radius: 13px;
  }
  .campus-tag { padding-left: 40px; font-size: 12px; }
  .campus-caption { display: none; }
  form { padding: 24px 22px 26px; }
  h1 { font-size: 23px; }
}
</style>
