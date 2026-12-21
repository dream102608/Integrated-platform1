<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { notifications } from '../api'
import { useAction } from '../session'

const router = useRouter()
const inbox = ref({ records: [], unreadCount: 0 })
const { run, pending, error } = useAction()

function load() {
  return run(async () => { inbox.value = await notifications.inbox() })
}
onMounted(load)

async function markRead(item) {
  await run(async () => {
    await notifications.read(item.id)
    inbox.value = await notifications.inbox()
  })
}

async function markAll() {
  await run(async () => {
    await notifications.readAll()
    inbox.value = await notifications.inbox()
    ElMessage.success('消息已全部标为已读')
  })
}

function open(item) {
  const query = item.bizId != null
    ? (item.bizType === 'PROJECT' ? { projectId: item.bizId }
      : item.bizType === 'COURSE' ? { courseId: item.bizId } : {}) : {}
  const target = item.bizType === 'PROJECT' ? { path: '/practice', query }
    : item.bizType === 'COURSE' ? { path: '/course', query }
      : item.bizType === 'RESOURCE' ? { path: '/resources', query }
        : item.bizType === 'ARCHIVE' ? { path: '/archive' }
          : item.bizType === 'CERTIFICATE' ? { path: '/certificates' }
            : null
  if (!item.readAt) markRead(item)
  if (target) router.push(target)
}
</script>

<template>
  <section class="panel">
    <div class="heading">
      <div>
        <h1>站内消息</h1>
        <p class="muted">未读 {{ inbox.unreadCount }} 条 · 最近最多显示 100 条</p>
      </div>
      <div class="module-buttons">
        <el-button :disabled="pending" @click="load">刷新</el-button>
        <el-button type="primary" :disabled="pending || !inbox.unreadCount" @click="markAll">全部已读</el-button>
      </div>
    </div>
    <p v-if="error" role="alert" class="error">{{ error }}</p>
    <p v-if="!pending && !inbox.records.length" class="empty">暂无站内消息。</p>
    <article v-for="item in inbox.records" :key="item.id" class="notification-row" :class="{ unread: !item.readAt }">
      <div>
        <div class="heading">
          <strong>{{ item.title }}</strong>
          <span class="badge">{{ item.readAt ? '已读' : '未读' }}</span>
        </div>
        <p class="module-copy">{{ item.message }}</p>
        <time class="muted">{{ item.createdAt?.replace('T', ' ') }}</time>
      </div>
      <div class="module-buttons">
        <el-button v-if="['PROJECT', 'COURSE', 'RESOURCE', 'ARCHIVE', 'CERTIFICATE'].includes(item.bizType)" text @click="open(item)">查看业务</el-button>
        <el-button v-if="!item.readAt" text :disabled="pending" @click="markRead(item)">标为已读</el-button>
      </div>
    </article>
  </section>
</template>

<style scoped>
.notification-row { display: grid; grid-template-columns: minmax(0,1fr) auto; gap: 14px; padding: 16px 0; border-bottom: 1px solid var(--line); }
.notification-row.unread { border-left: 3px solid var(--el-color-primary); padding-left: 12px; }
.notification-row .heading { margin-bottom: 4px; }
.notification-row .module-copy { margin: 6px 0; }
@media (max-width: 600px) { .notification-row { grid-template-columns: 1fr; } }
</style>
