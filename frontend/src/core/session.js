import { computed, ref, shallowRef } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { auth } from './api'

// undefined 表示尚未从服务器恢复会话，null 表示未登录。
export const identity = shallowRef()
export const activeGrant = computed(() =>
  identity.value?.grants?.find(grant => grant.id === identity.value.activeGrantId) ?? null,
)
export const canManageUsers = computed(() =>
  !identity.value?.mustChangePassword && activeGrant.value?.roleCode === 'PLATFORM_ADMIN',
)

export async function restoreSession() {
  try {
    identity.value = await auth.me()
  } catch (error) {
    identity.value = null
    if (error.status !== 401) ElMessage.error(error.message)
  }
}

// 登录失败保留表单；受保护的操作失败时，收回旧权限并重新判断落点。
export function useAction() {
  const router = useRouter()
  const pending = ref(false)
  const error = ref('')

  async function run(action) {
    if (pending.value) return false
    pending.value = true
    error.value = ''
    try {
      await action()
      return true
    } catch (err) {
      if (identity.value && (err.status === 401 || err.status === 403)) {
        ElMessage.error(err.message)
        if (err.status === 401) identity.value = null
        else await restoreSession()
        await router.replace(identity.value ? '/profile' : '/login')
      } else {
        error.value = err.message || '操作失败，请稍后重试'
      }
      return false
    } finally {
      pending.value = false
    }
  }

  return { pending, error, run }
}
