<script setup>
import { onMounted, ref } from 'vue'
import { practice } from '../api'
import { useAction } from '../session'

const { run, pending, error } = useAction()
const rows = ref([])
const colleges = ref([])
const filters = ref({ keyword: '', collegeOrgId: '' })
const categories = { REPORT: '总结报告', RESEARCH: '调研报告', MEDIA: '影像资料', NEWS: '新闻宣传', OTHER: '其他' }
const statuses = { APPROVED: '已通过', ARCHIVED: '已归档' }
const date = value => value?.replace('T', ' ').slice(0, 16)

function load() {
  return run(async () => {
    rows.value = await practice.showcase({
      keyword: filters.value.keyword.trim() || undefined,
      collegeOrgId: filters.value.collegeOrgId || undefined,
    })
  })
}

function reset() {
  filters.value = { keyword: '', collegeOrgId: '' }
  load()
}

onMounted(() => run(async () => {
  const [items, options] = await Promise.all([practice.showcase({}), practice.showcaseColleges()])
  rows.value = items
  colleges.value = options
}))
</script>

<template>
  <section class="panel outcomes">
    <div class="heading">
      <div>
        <h1>公益实践成果展示中心</h1>
        <p class="muted">展示已通过审核并公开的正式成果，可按成果名称和所属学院筛选。</p>
      </div>
      <div class="module-buttons">
        <router-link to="/practice">返回公益实践</router-link>
        <el-button :loading="pending" @click="load">刷新</el-button>
      </div>
    </div>
    <form class="filters" @submit.prevent="load">
      <label>成果名称
        <input v-model="filters.keyword" class="field" placeholder="输入成果名称关键字" maxlength="100" />
      </label>
      <label>所属学院
        <select v-model="filters.collegeOrgId" class="field">
          <option value="">全部学院</option>
          <option v-for="college in colleges" :key="college.id" :value="college.id">{{ college.name }}</option>
        </select>
      </label>
      <el-button native-type="submit" type="primary" :loading="pending">查询</el-button>
      <el-button :disabled="pending" @click="reset">重置</el-button>
    </form>
    <p v-if="error" role="alert" class="error">{{ error }}</p>
    <p v-if="!pending && !rows.length" class="empty">暂无符合条件的展示成果。</p>
    <div class="outcome-grid">
      <article v-for="item in rows" :key="item.id" class="outcome-card">
        <div class="heading">
          <strong>{{ item.title }}</strong>
          <span class="badge">{{ statuses[item.status] || item.status }}</span>
        </div>
        <p class="muted">{{ categories[item.category] || item.category }} · {{ item.collegeName }} ·
          {{ item.mode === 'ONLINE' ? '线上实践' : '线下实践' }}</p>
        <p class="muted">所属项目：{{ item.projectTitle }} · 提交人 {{ item.submitterName }}</p>
        <p class="module-copy">{{ item.summary }}</p>
        <ul v-if="item.attachments?.length" class="submission-files">
          <li v-for="file in item.attachments" :key="file.id">
            <a :href="`/api/files/${file.id}/download`">{{ file.originalName }}</a>
            <span class="muted">（{{ Math.ceil(file.fileSize / 1024) }} KB）</span>
          </li>
        </ul>
        <p class="muted">
          <span v-if="item.archivedAt">归档 {{ date(item.archivedAt) }}</span>
          <span v-else>提交 {{ date(item.createdAt) }}</span>
        </p>
      </article>
    </div>
  </section>
</template>

<style scoped>
.outcomes { overflow-wrap: anywhere; }
.filters { display: flex; flex-wrap: wrap; gap: 12px; align-items: end; margin: 14px 0; }
.filters .field { display: block; margin-top: 6px; min-width: 200px; }
.outcome-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(280px, 100%), 1fr)); gap: 16px; margin-top: 18px; }
.outcome-card { border: 1px solid var(--line); border-radius: 10px; padding: 16px; background: #fff; }
.outcome-card .heading { margin-bottom: 6px; }
.outcome-card .module-copy { white-space: pre-wrap; margin: 8px 0; }
</style>