<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElDialog, ElMessage, ElPagination } from 'element-plus'
import 'element-plus/es/components/dialog/style/css'
import 'element-plus/es/components/pagination/style/css'
import { Refresh } from '@element-plus/icons-vue'
import PasswordForm from '../components/PasswordForm.vue'
import { users } from '../api'
import { accountStatuses } from '../management'
import { identity, useAction } from '../session'

const page = ref(1)
const size = 10
const total = ref(0)
const records = ref([])
const { pending, error, run } = useAction()

function load(nextPage = page.value) {
  return run(async () => {
    const data = await users.page(nextPage, size)
    page.value = nextPage
    total.value = data.total
    records.value = data.records
  })
}

onMounted(() => load(1))

const visible = ref(false)
const target = ref(null)
const reset = ref(false)
const disabling = computed(() => target.value?.userStatus === 'ACTIVE')
const title = computed(() => reset.value ? '重置密码' : disabling.value ? '停用账号' : '启用账号')
const { pending: saving, error: saveError, run: save } = useAction()

function openDialog(user, isReset) {
  target.value = user
  reset.value = isReset
  saveError.value = ''
  visible.value = true
}

async function confirm({ newPassword } = {}) {
  const done = await save(async () => {
    if (reset.value) await users.password(target.value.id, newPassword)
    else await users.status(target.value.id, disabling.value ? 'DISABLED' : 'ACTIVE')
  })
  if (!done) return
  visible.value = false
  ElMessage.success(`${title.value}成功`)
  await load(page.value)
}
</script>

<template>
  <section class="panel">
    <div class="heading">
      <div>
        <h1>账号安全</h1>
        <p class="muted">仅平台超级管理员可启停其他账号或重置密码。</p>
      </div>
      <el-button :icon="Refresh" :loading="pending" :disabled="saving" @click="load(page)">刷新</el-button>
    </div>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-if="pending && !records.length" class="empty" role="status">正在加载账号…</p>
    <p v-else-if="!error && !records.length" class="empty">暂无账号</p>
    <div v-if="records.length" class="table-wrap">
      <table>
        <thead>
          <tr><th>用户名</th><th>姓名</th><th>账号状态</th><th>登录改密</th><th>操作</th></tr>
        </thead>
        <tbody>
          <tr v-for="user in records" :key="user.id">
            <td data-label="用户名">{{ user.username }}</td>
            <td data-label="姓名">{{ user.realName }}</td>
            <td data-label="账号状态">
              <span class="badge" :class="user.userStatus === 'ACTIVE' ? 'success' : user.userStatus === 'DISABLED' ? 'danger' : ''">
                {{ accountStatuses[user.userStatus] || user.userStatus }}
              </span>
            </td>
            <td data-label="登录改密">{{ user.mustChangePassword ? '下次登录须改密' : '无需改密' }}</td>
            <td data-label="操作">
              <span v-if="user.id === identity.id" class="muted">当前账号</span>
              <div v-else>
                <el-button link :disabled="saving" :type="user.userStatus === 'ACTIVE' ? 'danger' : 'primary'"
                  @click="openDialog(user, false)">{{ user.userStatus === 'ACTIVE' ? '停用' : '启用' }}</el-button>
                <el-button link type="primary" :disabled="saving" @click="openDialog(user, true)">重置密码</el-button>
              </div>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <div v-if="!error && total" class="pager">
      <span class="muted">共 {{ total }} 个账号</span>
      <el-pagination :current-page="page" :page-size="size" :total="total" :pager-count="5"
        layout="prev, pager, next" :disabled="pending || saving" @current-change="load" />
    </div>
  </section>

  <el-dialog v-model="visible" :title="title" width="min(440px, 92vw)" destroy-on-close align-center
    :close-on-click-modal="false" :close-on-press-escape="!saving" :show-close="!saving">
    <template v-if="target">
      <strong>{{ target.realName }}（{{ target.username }}）</strong>
      <p v-if="reset" class="notice">重置后，原会话将失效，用户下次登录时须修改密码。</p>
      <p v-else class="notice">{{ disabling ? '停用后将无法登录，历史数据会保留。' : '启用后将恢复该账号的登录权限。' }}</p>
      <password-form v-if="reset" reset show-cancel :pending="saving" :error="saveError"
        @submit="confirm" @cancel="visible = false" />
      <template v-else>
        <p v-if="saveError" class="error" role="alert">{{ saveError }}</p>
        <div class="actions">
          <el-button :disabled="saving" @click="visible = false">取消</el-button>
          <el-button :type="disabling ? 'danger' : 'primary'" :loading="saving" @click="confirm()">
            {{ title }}
          </el-button>
        </div>
      </template>
    </template>
  </el-dialog>
</template>

<style scoped>
td div { display: flex; flex-wrap: wrap; gap: 4px 12px; }
</style>
