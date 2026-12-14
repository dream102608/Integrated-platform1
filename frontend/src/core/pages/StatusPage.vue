<script setup>
import { onMounted, ref } from 'vue'
import { Coin, Monitor, Refresh } from '@element-plus/icons-vue'
import { getHealth } from '../api'

const services = [
  { key: 'backend', name: '后端服务', icon: Monitor },
  { key: 'database', name: '数据库', icon: Coin },
]
const result = ref(null)
const pending = ref(false)
const checkedAt = ref('')
const error = ref('')

async function refresh() {
  if (pending.value) return
  pending.value = true
  error.value = ''
  try {
    result.value = await getHealth()
  } catch (err) {
    // 数据库不可用时，503 的 data 仍包含后端与数据库各自的状态。
    result.value = err.data
    error.value = err.message
  } finally {
    checkedAt.value = new Date().toLocaleString('zh-CN', { hour12: false })
    pending.value = false
  }
}

function statusOf(key) {
  if (!checkedAt.value || pending.value) return '检测中…'
  if (result.value?.[key] === 'UP') return '运行正常'
  if (result.value?.[key] === 'DOWN') return '不可用'
  return key === 'backend' ? '连接失败' : '未知'
}

onMounted(refresh)
</script>

<template>
  <section class="narrow panel">
    <div class="heading">
      <h1>系统状态</h1>
      <el-button :loading="pending" :icon="Refresh" @click="refresh">刷新</el-button>
    </div>
    <p class="muted">{{ checkedAt ? `上次检测：${checkedAt}` : '正在检测服务…' }}</p>
    <div aria-live="polite">
      <div v-for="service in services" :key="service.key" class="row">
        <component :is="service.icon" class="service-icon" aria-hidden="true" />
        <strong>{{ service.name }}</strong>
        <span class="badge" :class="{ success: checkedAt && !pending && result?.[service.key] === 'UP',
          danger: checkedAt && !pending && (result?.[service.key] === 'DOWN' || (!result && service.key === 'backend')) }">
          {{ statusOf(service.key) }}
        </span>
      </div>
      <p v-if="error" class="error" role="alert">{{ error }}</p>
    </div>
  </section>
</template>

<style scoped>
.service-icon { width: 24px; color: var(--el-color-primary); }
.badge { margin-left: auto; }
</style>
