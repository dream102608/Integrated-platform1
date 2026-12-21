<script setup>
import { onMounted, ref } from 'vue'
import { ElPagination } from 'element-plus'
import 'element-plus/es/components/pagination/style/css'
import { auditLogs } from '../api'
import { activeGrant, useAction } from '../session'

const page = ref(1)
const size = ref(20)
const total = ref(0)
const records = ref([])
const filters = ref({ action: '', bizType: '', actorKeyword: '', from: '', to: '' })
const { pending, error, run } = useAction()
const types = [
  ['USER', '用户'], ['ORG', '组织'], ['FILE', '附件'], ['PROJECT', '公益项目'],
  ['PARTICIPANT', '实践参与'], ['COURSE', '课程'], ['ATTEMPT', '考试'], ['ENROLLMENT', '选课'],
]
const names = {
  USER: '用户', ORG: '组织', FILE: '附件', PROJECT: '公益项目', PARTICIPANT: '实践参与',
  COURSE: '课程', ATTEMPT: '考试', ENROLLMENT: '选课',
}

function load(nextPage = page.value) {
  return run(async () => {
    const params = Object.fromEntries(Object.entries(filters.value).filter(([, value]) => value))
    const result = await auditLogs({ ...params, page: nextPage, size: size.value })
    page.value = nextPage
    total.value = result.total
    records.value = result.records
  })
}

function search() { return load(1) }
function clear() {
  filters.value = { action: '', bizType: '', actorKeyword: '', from: '', to: '' }
  return load(1)
}
onMounted(() => load(1))
</script>

<template>
  <section class="panel">
    <div class="heading">
      <div><h1>操作日志</h1><p class="muted">{{ activeGrant.orgName }} · 当前授权范围内的操作记录</p></div>
      <el-button :disabled="pending" @click="load()">刷新</el-button>
    </div>
    <form class="audit-filters" @submit.prevent="search">
      <label>操作<input v-model.trim="filters.action" class="field" maxlength="40" placeholder="例如 PASSWORD_RESET" /></label>
      <label>业务类型<select v-model="filters.bizType" class="field">
        <option value="">全部类型</option><option v-for="[key, name] in types" :key="key" :value="key">{{ name }}</option>
      </select></label>
      <label>操作人<input v-model.trim="filters.actorKeyword" class="field" maxlength="100" placeholder="姓名或用户名" /></label>
      <label>开始时间<input v-model="filters.from" type="datetime-local" class="field" /></label>
      <label>结束时间<input v-model="filters.to" type="datetime-local" class="field" /></label>
      <div class="module-buttons">
        <el-button type="primary" native-type="submit" :loading="pending">查询</el-button>
        <el-button :disabled="pending" @click="clear">清空</el-button>
      </div>
    </form>
    <p v-if="error" role="alert" class="error">{{ error }}</p>
    <p v-else-if="pending && !records.length" class="empty">正在加载日志…</p>
    <p v-else-if="!records.length" class="empty">当前条件没有操作记录。</p>
    <div v-if="records.length" class="table-wrap">
      <table>
        <thead><tr><th>时间</th><th>操作人</th><th>操作</th><th>业务</th><th>记录编号</th></tr></thead>
        <tbody>
          <tr v-for="row in records" :key="row.id">
            <td data-label="时间">{{ row.createdAt.replace('T', ' ') }}</td>
            <td data-label="操作人">{{ row.actorName }}（{{ row.actorUsername }}）</td>
            <td data-label="操作">{{ row.action }}</td>
            <td data-label="业务">{{ names[row.bizType] || row.bizType }}</td>
            <td data-label="记录编号">{{ row.bizId }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <el-pagination v-if="total" class="audit-pagination" layout="total, prev, pager, next, sizes"
      :total="total" :current-page="page" :page-size="size" :page-sizes="[10,20,50,100]"
      @current-change="load" @size-change="value => { size = value; load(1) }" />
  </section>
</template>

<style scoped>
.audit-filters { display: grid; grid-template-columns: repeat(auto-fit,minmax(min(190px,100%),1fr)); gap: 12px; align-items: end; }
.audit-filters .field { display: block; margin-top: 5px; }
.audit-pagination { justify-content: flex-end; margin-top: 18px; }
</style>
