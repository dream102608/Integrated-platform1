import { computed, ref, shallowRef } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { auth } from './api'
import { creatableRoles } from './management'

// undefined 表示尚未从服务器恢复会话，null 表示未登录。
export const identity = shallowRef()
// 同源标签共享 Session Cookie。只广播“发生变化”，身份、密码、邀请码均不写入浏览器存储。
const changes = typeof BroadcastChannel === 'function' ? new BroadcastChannel('platform-session') : null
let revision = 0

export function setIdentity(value) {
  revision++
  identity.value = value
  changes?.postMessage('changed')
}

export function syncOtherTabs(router) {
  if (!changes) return
  changes.onmessage = async () => {
    // 先卸载原授权下的页面，避免旧列表、附件或答卷留在新账号的界面上。
    revision++
    identity.value = undefined
    await restoreSession()
    await router.replace(identity.value ? '/dashboard' : '/login')
  }
}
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
  const current = ++revision
  try {
    // 访客探测不会制造 401；已有身份的导航走受保护的本人接口，对齐服务端的失效语义。
    const value = identity.value ? await auth.me() : await auth.session()
    if (current === revision) identity.value = value
  } catch (error) {
    if (current !== revision) return
    identity.value = null
    ElMessage.error(error.message)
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
    const startedAs = identity.value
    try {
      await action()
      return true
    } catch (err) {
      if (startedAs && identity.value === startedAs && (err.status === 401 || err.status === 403)) {
        // 403 可能是某个业务动作不允许，不一定是登录失效。只在身份改变时离开当前表单。
        await restoreSession()
        const now = identity.value
        if (!now || now.id !== startedAs.id || now.activeGrantId !== startedAs.activeGrantId ||
            now.mustChangePassword !== startedAs.mustChangePassword) {
          ElMessage.error(err.message)
          await router.replace(now ? '/dashboard' : '/login')
          return false
        }
      }
      error.value = err.message || '操作失败，请稍后重试'
      return false
    } finally {
      pending.value = false
    }
  }

  return { pending, error, run }
}
