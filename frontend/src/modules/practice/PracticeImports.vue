<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { orgs, practiceImports } from '../../core/api'
import { activeGrant, canManageDirectory, identity, useAction } from '../../core/session'

const { run, pending, error } = useAction()
const organizations = ref([])
const batches = ref([])
const records = ref([])
const selected = ref(null)
const file = ref(null)
const scopeOrgId = ref(null)
const student = computed(() => activeGrant.value?.roleCode === 'STUDENT')

async function load() {
  records.value = await practiceImports.externalHours()
  if (!student.value && canManageDirectory.value) {
    const [tree, imports] = await Promise.all([orgs.tree(), practiceImports.batches()])
    organizations.value = tree.filter(node => node.status === 'ACTIVE')
    batches.value = imports
    scopeOrgId.value ??= activeGrant.value?.orgId
  }
}

onMounted(() => run(load))

async function upload() {
  if (!file.value || !scopeOrgId.value) return
  await run(async () => {
    const result = await practiceImports.upload(scopeOrgId.value, file.value)
    ElMessage.success(`导入完成：成功 ${result.imported} 条，失败 ${result.failed} 条，重复 ${result.duplicates} 条`)
    file.value = null
    await load()
    await detail(result.batchId)
  })
}

async function detail(id) {
  await run(async () => { selected.value = await practiceImports.batch(id) })
}

function exportCsv() {
  const quote = value => {
    const text = String(value ?? '').replaceAll('"', '""')
    return `"${/^\s*[=+@-]/.test(text) ? "'" : ''}${text}"`
  }
  const rows = [['学号', '姓名', '活动名称', '来源', '记录编号', '时长(小时)', '完成时间'],
    ...records.value.map(row => [row.studentNo, row.studentName, row.activityName, row.externalSource,
      row.externalKey, row.hours, row.completedAt?.replace('T', ' ')]),
  ]
  const link = document.createElement('a')
  link.href = URL.createObjectURL(new Blob(['\ufeff', rows.map(row => row.map(quote).join(',')).join('\r\n')],
    { type: 'text/csv;charset=utf-8' }))
  link.download = '第三方实践时长明细.csv'
  link.click()
  setTimeout(() => URL.revokeObjectURL(link.href), 1000)
}
</script>

<template>
  <section class="panel practice-imports">
    <div class="heading">
      <div>
        <h1>{{ student ? '第三方实践时长' : '第三方时长导入' }}</h1>
        <p class="muted">已导入的有效记录会计入学生实践时长，不会自动生成项目证书。</p>
      </div>
      <div class="module-buttons">
        <a v-if="!student && canManageDirectory" href="/api/practice/import-template" download>下载导入模板</a>
        <el-button :disabled="pending || !records.length" @click="exportCsv">导出明细 CSV</el-button>
      </div>
    </div>
    <p v-if="error" role="alert" class="error">{{ error }}</p>
    <form v-if="!student && canManageDirectory" class="module-fields" @submit.prevent="upload">
      <label>导入范围
        <select v-model.number="scopeOrgId" class="field" required>
          <option v-for="org in organizations" :key="org.id" :value="org.id">
            {{ { PLATFORM: '平台', SCHOOL: '学校', COLLEGE: '学院', CLASS: '班级' }[org.orgType] }} · {{ org.orgName }}
          </option>
        </select>
      </label>
      <label>XLSX 文件（最多 2000 行，单个不超过 10 MB）
        <input class="field" type="file" accept=".xlsx" required :disabled="pending"
          @change="file = $event.target.files?.[0] || null" />
      </label>
      <el-button type="primary" native-type="submit" :loading="pending">校验并导入</el-button>
    </form>
    <p v-if="!student && canManageDirectory" class="muted">
      首行列顺序：学号、来源、记录编号、活动名称、时长(小时)、完成时间。每行独立校验；相同来源和记录编号只会导入一次。
    </p>
    <div v-if="batches.length" class="module-block">
      <h2>导入批次</h2>
      <div v-for="batch in batches" :key="batch.id" class="row">
        <span>{{ batch.fileName }} · {{ batch.createdAt?.replace('T', ' ') }} · 成功 {{ batch.successCount }} / {{ batch.totalCount }}，失败或重复 {{ batch.failedCount }}</span>
        <el-button text @click="detail(batch.id)">查看逐行结果</el-button>
        <a v-if="batch.sourceFileId" :href="`/api/files/${batch.sourceFileId}/download`">下载原文件</a>
      </div>
      <div v-if="selected" class="module-block">
        <h3>批次 #{{ selected.batch.id }} 逐行校验</h3>
        <div v-for="row in selected.rows" :key="row.id" class="row">
          <span>第 {{ row.rowNo }} 行 · {{ row.externalKey || '无记录编号' }} · {{ row.activityName || '无活动名称' }}</span>
          <span class="badge">{{ { IMPORTED: '已导入', FAILED: '失败', DUPLICATE: '重复' }[row.rowStatus] }}</span>
          <span v-if="row.errorMessage" class="notice">{{ row.errorMessage }}</span>
        </div>
      </div>
    </div>
    <div class="module-block">
      <h2>有效记录</h2>
      <p v-if="!records.length" class="empty">暂无第三方实践时长记录。</p>
      <div v-for="row in records" :key="row.id" class="row">
        <span v-if="!student">{{ row.studentName }}（{{ row.studentNo }}） · </span>
        <strong>{{ row.activityName }}</strong>
        <span>{{ row.hours }} 小时 · {{ row.completedAt?.replace('T', ' ') }} · {{ row.externalSource }} #{{ row.externalKey }}</span>
      </div>
    </div>
  </section>
</template>
