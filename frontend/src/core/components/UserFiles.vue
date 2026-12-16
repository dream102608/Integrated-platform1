<script setup>
import { ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Download, Refresh, Upload } from '@element-plus/icons-vue'
import { http } from '../api'
import { activeGrant, useAction } from '../session'

const props = defineProps({ userId: { type: Number, required: true } })
const { pending, error, run } = useAction()
const picker = ref(null)
const files = ref([])
const ready = ref(false)
const operation = ref(null)
let controller
let task

// 共用会话错误处理。切换人员或授权时，旧请求即使晚到也不能覆盖新列表或触发下载。
function request(action, send, accept) {
  if (pending.value) return
  const { signal } = controller
  operation.value = action
  task = run(async () => {
    try {
      const result = await send(signal)
      if (!signal.aborted) accept(result)
    } catch (err) {
      if (signal.aborted) return
      if (err.status === 401 || err.status === 403) files.value = []
      throw err
    }
  })
}

function load() {
  ready.value = false
  files.value = []
  request('list', signal => http.get('/files', { params: { userId: props.userId }, signal }), data => {
    files.value = data
    ready.value = true
  })
}

watch([() => props.userId, () => activeGrant.value?.id], async (_, __, onCleanup) => {
  const next = new AbortController()
  controller = next
  onCleanup(() => next.abort())
  files.value = []
  ready.value = false
  error.value = ''
  // 等上一次 run 释放 pending，再加载新用户；快速连续切换时只保留最后一个请求。
  await task
  if (!next.signal.aborted) load()
}, { immediate: true })

function upload(event) {
  const file = event.target.files[0]
  event.target.value = '' // 选错后仍能再次选择同名文件
  if (!file || pending.value) return
  if (!file.size) return ElMessage.warning('附件不能为空')
  if (file.size > 10 * 1024 * 1024) return ElMessage.warning('附件不能超过 10 MB')
  if (!/\.(png|jpe?g|pdf|docx|xlsx)$/i.test(file.name)) return ElMessage.warning('请选择支持的文件格式')

  // 浏览器自动补齐 multipart 边界。上传结果是数据库实际生成的记录，不预先插入临时行。
  const data = new FormData()
  data.append('userId', props.userId)
  data.append('file', file)
  request('upload', signal => http.post('/files', data, { signal, timeout: 60000 }), saved => {
    files.value.unshift(saved)
    ElMessage.success('附件已上传')
  })
}

function download(file) {
  // 统一拦截器会把失败响应中的 JSON 还原为业务错误；只有成功的二进制数据才创建下载链接。
  request(file.id, signal => http.get(`/files/${file.id}/download`, {
    responseType: 'blob', signal, timeout: 60000,
  }), blob => {
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = file.originalName
    link.click()
    setTimeout(() => URL.revokeObjectURL(link.href), 1000)
  })
}

function sizeText(bytes) {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`
}
</script>

<template>
  <div class="heading">
    <h2>资料附件</h2>
    <div>
      <el-button :icon="Refresh" :disabled="pending" :loading="pending && operation === 'list'"
        @click="load">刷新</el-button>
      <el-button type="primary" :icon="Upload" :disabled="pending || !ready"
        :loading="pending && operation === 'upload'" @click="picker.click()">上传附件</el-button>
      <input :key="userId" ref="picker" type="file" hidden accept=".png,.jpg,.jpeg,.pdf,.docx,.xlsx" @change="upload" />
    </div>
  </div>
  <p class="muted hint">支持 PNG、JPEG、PDF、DOCX、XLSX，单个文件不超过 10 MB。</p>
  <p v-if="error" class="error" role="alert">{{ error }}</p>
  <p v-if="pending && operation === 'list'" class="empty" role="status">正在加载附件…</p>
  <p v-else-if="ready && !files.length" class="empty">暂无附件</p>
  <div v-for="file in files" :key="file.id" class="row">
    <div class="details">
      <strong>{{ file.originalName }}</strong>
      <p class="muted">{{ sizeText(file.fileSize) }} · {{ file.createdAt.replace('T', ' ') }}</p>
    </div>
    <el-button link type="primary" :icon="Download" :disabled="pending" :loading="pending && operation === file.id"
      :aria-label="`下载 ${file.originalName}`" @click="download(file)">下载</el-button>
  </div>
</template>

<style scoped>
.hint { margin: 12px 0 16px; }
.muted { font-size: 14px; }
.row { justify-content: space-between; }
.details { min-width: 0; overflow-wrap: anywhere; }
</style>
