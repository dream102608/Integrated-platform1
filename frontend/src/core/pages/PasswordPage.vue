<script setup>
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import PasswordForm from '../components/PasswordForm.vue'
import { auth } from '../api'
import { identity, setIdentity, useAction } from '../session'

const router = useRouter()
const { pending, error, run } = useAction()

function changePassword({ oldPassword, newPassword }) {
  run(async () => {
    setIdentity(await auth.password(oldPassword, newPassword))
    ElMessage.success('密码已修改')
    await router.replace('/dashboard')
  })
}
</script>

<template>
  <section class="narrow panel">
    <h1>修改密码</h1>
    <p v-if="identity.mustChangePassword" class="notice">
      首次登录或密码被重置后，请先修改密码再使用平台。
    </p>
    <password-form :pending="pending" :error="error" :show-cancel="!identity.mustChangePassword"
      @submit="changePassword" @cancel="router.push('/profile')" />
  </section>
</template>
