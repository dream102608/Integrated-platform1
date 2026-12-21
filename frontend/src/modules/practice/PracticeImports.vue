<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { orgs, practiceImports } from '../../core/api'
import { activeGrant, canManageDirectory, useAction } from '../../core/session'
import ReviewButtons from '../../core/components/ReviewButtons.vue'

const { run, pending, error } = useAction()
const organizations = ref([])
const batches = ref([])
const records = ref([])
const hourRows = ref([])
const selected = ref(null)
const file = ref(null)
const scopeOrgId = ref(null)
const importType = ref('EXTERNAL')
const overwrite = ref(false)
const hourFilter = ref('PENDING')
const hourForm = ref({ studentNo: '', activityName: '', hours: 1, completedAt: '' })
const student = computed(() => activeGrant.value?.roleCode === 'STUDENT')
const reviewStates = { PENDING: '待审核', APPROVED: '已通过', REJECTED: '已驳回' }
const batchTypeNames = { EXTERNAL: '第三方数据', OFFLINE: '线下时长' }

async function load() {
  records.value = await practiceImports.externalHours()
  if (!student.value && canManageDirectory.value) {
    const [tree, imports, hours] = await Promise.all([
      orgs.tree(), practiceImports.batches(),
      practiceImports.hours({ status: hourFilter.value || undefined }),
    ])
    organizations.value = tree.filter(node => node.status === 'ACTIVE')
    batches.value = imports
    hourRows.value = hours
    scopeOrgId.value ??= activeGrant.value?.orgId
  }
}

onMounted(() => run(load))

function reloadHours() {
  if (student.value || !canManageDirectory.value) return
  run(async () => { hourRows.value = await practiceImports.hours({ status: hourFilter.value || undefined }) })
}

async function upload() {
  if (!file.value || !scopeOrgId.value) return
  await run(async () => {
    const result = await practiceImports.upload(scopeOrgId.value, file.value, importType.value, overwrite.value)
    ElMessage.success(`导入完成：成功 ${result.imported} 条，失败 ${result.failed} 条，重复 ${result.duplicates} 条`)
    file.value = null
    await load()
    await detail(result.batchId)
  })
}

async function detail(id) {
  await run(async () => { selected.value = await practiceImports.batch(id) })
}

function revokeBatch(batch) {
  if (!window.confirm(`确定撤回批次 #${batch.id}？该批次记录将不再计入公益时长。`)) return
  run(async () => {
    const count = await practiceImports.revokeBatch(batch.id)
    ElMessage.success(`已撤回 ${count} 条记录，学生累计时长已重新计算`)
    await load()
  })
}

function createHour() {
  run(async () => {
    if (!hourForm.value.studentNo.trim() || !hourForm.value.activityName.trim() || !hourForm.value.completedAt) {
      return ElMessage.info('请填写学号、活动名称和完成时间')
    }
    await practiceImports.createHour({
      studentNo: hourForm.value.studentNo.trim(),
      activityName: hourForm.value.activityName.trim(),
      hours: Number(hourForm.value.hours),
      completedAt: hourForm.value.completedAt,
    })
    ElMessage.success('线下时长已录入，等待审核')
    hourForm.value = { studentNo: '', activityName: '', hours: 1, completedAt: '' }
    await load()
  })
}

function reviewHour(row, decision) {
  run(async () => {
    await practiceImports.reviewHour(row.id, decision)
    ElMessage.success('审核完成')
    await load()
  })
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
  link.download = '公益时长明细.csv'
  link.click()
  setTimeout(() => URL.revokeObjectURL(link.href), 1000)
}
</script>

<template>
  <section class="panel practice-imports">
    <div class="heading">
      <div>
        <h1>{{ student ? '我的公益时长记录' : '公益时长导入与审核' }}</h1>
        <p class="muted">已通过审核的有效记录会计入学生实践时长；第三方数据不会自动生成项目证书。</p>
      </div>
      <div class="module-buttons">
        <template v-if="!student && canManageDirectory">
          <a href="/api/practice/import-template" download>第三方模板</a>
          <a href="/api/practice/offline-template" download>线下时长模板</a>
        </template>
        <el-button :disabled="pending || !records.length" @click="exportCsv">导出明细 CSV</el-button>
      </div>
    </div>
    <p v-if="error" role="alert" class="error">{{ error }}</p>

    <template v-if="!student && canManageDirectory">
      <h2>Excel 批量导入</h2>
      <form class="module-fields" @submit.prevent="upload">
        <label>导入范围
          <select v-model.number="scopeOrgId" class="field" required>
            <option v-for="org in organizations" :key="org.id" :value="org.id">
              {{ { PLATFORM: '平台', SCHOOL: '学校', COLLEGE: '学院', CLASS: '班级' }[org.orgType] }} · {{ org.orgName }}
            </option>
          </select>
        </label>
        <label>数据类型
          <select v-model="importType" class="field">
            <option value="EXTERNAL">第三方实践数据（立即生效）</option>
            <option value="OFFLINE">线下实践时长（导入后待审核）</option>
          </select>
        </label>
        <label>XLSX 文件（最多 2000 行，单个不超过 10 MB）
          <input class="field" type="file" accept=".xlsx" required :disabled="pending"
            @change="file = $event.target.files?.[0] || null" />
        </label>
        <label class="check-line"><input type="checkbox" v-model="overwrite" /> 重复记录覆盖（同学号、活动名称、完成时间）</label>
        <el-button type="primary" native-type="submit" :loading="pending">校验并导入</el-button>
      </form>
      <p class="muted">
        第三方模板列顺序：学号、来源、记录编号、活动名称、时长(小时)、完成时间；线下模板列顺序：学号、活动名称、时长(小时)、完成时间。
        每行独立校验；按学号、活动名称、完成时间联合判重。
      </p>

      <div class="module-block">
        <h2>线下公益时长录入（单条）</h2>
        <form class="module-fields" @submit.prevent="createHour">
          <label>学号<input class="field" v-model.trim="hourForm.studentNo" maxlength="64" required /></label>
          <label>活动名称<input class="field" v-model.trim="hourForm.activityName" maxlength="200" required /></label>
          <label>时长（小时）<input class="field" v-model.number="hourForm.hours" type="number" min="0.01"
            max="9999.99" step="0.01" required /></label>
          <label>完成时间<input class="field" v-model="hourForm.completedAt" type="datetime-local" required /></label>
          <el-button type="primary" native-type="submit" :loading="pending">提交审核</el-button>
        </form>
      </div>

      <div class="module-block">
        <div class="heading">
          <h2>线下时长审核</h2>
          <select v-model="hourFilter" class="field" style="max-width: 180px" @change="reloadHours">
            <option value="PENDING">待审核</option>
            <option value="APPROVED">已通过</option>
            <option value="REJECTED">已驳回</option>
            <option value="">全部</option>
          </select>
        </div>
        <p v-if="!hourRows.length" class="empty">当前筛选下没有线下时长记录。</p>
        <div v-for="row in hourRows" :key="row.id" class="module-block">
          <div class="heading">
            <span><strong>{{ row.studentName }}</strong>（{{ row.studentNo || '未登记学号' }}） · {{ row.activityName }}</span>
            <span class="badge">{{ reviewStates[row.approvalStatus] }}</span>
          </div>
          <p class="muted">{{ row.hours }} 小时 · 完成时间 {{ row.completedAt?.replace('T', ' ').slice(0, 16) }}
            <span v-if="row.submitterName"> · 提交人 {{ row.submitterName }}</span>
            <span v-if="row.reviewedAt"> · 审核 {{ row.reviewedAt.replace('T', ' ').slice(0, 16) }}
              {{ row.reviewerName || '' }}</span>
          </p>
          <p v-if="row.reviewReason" class="notice">审核意见：{{ row.reviewReason }}</p>
          <div v-if="row.approvalStatus === 'PENDING'">
            <ReviewButtons :pending="pending" @decide="reviewHour(row, $event)" />
          </div>
        </div>
      </div>

      <div v-if="batches.length" class="module-block">
        <h2>导入批次</h2>
        <div v-for="batch in batches" :key="batch.id" class="row">
          <span>[{{ batchTypeNames[batch.batchType] || batch.batchType }}] {{ batch.fileName }} ·
            {{ batch.createdAt?.replace('T', ' ') }} · 成功 {{ batch.successCount }} / {{ batch.totalCount }}，
            失败或重复 {{ batch.failedCount }} · {{ batch.batchStatus === 'REVOKED' ? '已撤回' : '有效' }}</span>
          <el-button text @click="detail(batch.id)">查看逐行结果</el-button>
          <a v-if="batch.sourceFileId" :href="`/api/files/${batch.sourceFileId}/download`">下载原文件</a>
          <el-button v-if="batch.batchStatus !== 'REVOKED'" text type="danger" :disabled="pending"
            @click="revokeBatch(batch)">撤回批次</el-button>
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
    </template>

    <div class="module-block">
      <h2>有效记录</h2>
      <p v-if="!records.length" class="empty">暂无公益实践时长记录。</p>
      <div v-for="row in records" :key="row.id" class="row">
        <span v-if="!student">{{ row.studentName }}（{{ row.studentNo }}） · </span>
        <strong>{{ row.activityName }}</strong>
        <span>{{ row.hours }} 小时 · {{ row.completedAt?.replace('T', ' ') }} ·
          {{ row.entryType === 'OFFLINE' ? '线下录入' : `${row.externalSource} #${row.externalKey}` }}</span>
      </div>
    </div>
  </section>
</template>

<style scoped>
.check-line { display: flex; align-items: center; gap: 6px; }
</style>