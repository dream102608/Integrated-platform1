import { computed, ref, shallowRef } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { auth } from './api'
import { creatableRoles } from './management'

// undefined 表示尚未从服务器恢复会话，null 表示未登录。
export const identity = shallowRef()
export const activeGrant = computed(() =>
  identity.value?.grants?.find(grant => grant.id === identity.value.activeGrantId) ?? null,
)
export const canManageUsers = computed(() =>
  !identity.value?.mustChangePassword && activeGrant.value?.roleCode === 'PLATFORM_ADMIN',
)
// 只读当前绑定，不能把账号其他身份的权限带到本次操作中。最终以服务端校验为准。
export const allowedRoles = computed(() => identity.value?.mustChangePassword
  ? [] : creatableRoles[activeGrant.value?.roleCode] ?? [])
export const canManageDirectory = computed(() => allowedRoles.value.length > 0)

// 新增人员、批量导入及本人改密共用 BCrypt 的字节上限。密码允许含首尾空格，
// 仅判断是否全为空白，不应把 trim 后的值发给后端。
export function passwordError(password, label = '初始密码') {
  if (!password.trim()) return `${label}不能全为空白`
  const length = [...password].length
  if (length < 8 || length > 64) return `${label}长度须为 8–64 个字符`
  if (new TextEncoder().encode(password).length > 72) return `${label}超过 72 字节，请缩短密码`
  return ''
}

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
