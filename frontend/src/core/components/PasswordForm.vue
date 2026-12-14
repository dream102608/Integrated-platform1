<script setup>
import { ref } from 'vue'

const props = defineProps({
  reset: Boolean,
  showCancel: Boolean,
  pending: Boolean,
  error: String,
})
const emit = defineEmits(['submit', 'cancel'])
const oldPassword = ref('')
const newPassword = ref('')
const confirmation = ref('')
const validation = ref('')

function validate() {
  const password = newPassword.value
  if (!props.reset && oldPassword.value === '') return '请输入当前密码'
  if (!password.trim()) return '新密码不能全为空白'
  const length = [...password].length
  if (length < 8 || length > 64) return '新密码长度须为 8–64 个字符'
  if (new TextEncoder().encode(password).length > 72) return '新密码超过 72 字节，请缩短密码'
  if (password === oldPassword.value) return '新密码不能与当前密码相同'
  if (password !== confirmation.value) return '两次输入的新密码不一致'
  return ''
}

function submit() {
  validation.value = validate()
  if (!validation.value) emit('submit', { oldPassword: oldPassword.value, newPassword: newPassword.value })
}
</script>

<template>
  <form @submit.prevent="submit">
    <template v-if="!reset">
      <label for="current-password">当前密码</label>
      <el-input id="current-password" v-model="oldPassword" type="password" size="large" show-password
        placeholder="请输入当前密码" autocomplete="current-password" />
    </template>
    <label for="new-password">新密码</label>
    <el-input id="new-password" v-model="newPassword" type="password" size="large" show-password
      placeholder="请输入新密码" autocomplete="new-password" />
    <p class="muted">8–64 个字符，最多 72 个 UTF-8 字节，不能与原密码相同。</p>
    <label for="confirmation">确认新密码</label>
    <el-input id="confirmation" v-model="confirmation" type="password" size="large" show-password
      placeholder="请再次输入新密码" autocomplete="new-password" />
    <p v-if="validation || error" class="error" role="alert">{{ validation || error }}</p>
    <div class="actions">
      <el-button v-if="showCancel" :disabled="pending" @click="emit('cancel')">取消</el-button>
      <el-button type="primary" native-type="submit" :loading="pending">
        {{ reset ? '确认重置' : '确认修改' }}
      </el-button>
    </div>
  </form>
</template>
