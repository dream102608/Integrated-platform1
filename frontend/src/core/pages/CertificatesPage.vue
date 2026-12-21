<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { certificates } from '../api'
import { activeGrant, useAction } from '../session'

const student = computed(() => activeGrant.value?.roleCode === 'STUDENT')
const { run, pending, error } = useAction()
const rows = ref({ total: 0, records: [] })
const filters = ref({ keyword: '', type: '' })
const pager = ref({ page: 1, size: 10 })
const preview = ref(null)
const previewVisible = ref(false)
const detailLoading = ref(false)
const detailError = ref('')

const typeNames = { PRACTICE: '公益实践证书', COURSE: '在线课程证书' }
const short = value => value?.replace('T', ' ').slice(0, 16) || '—'
const hours = value => Number(value || 0).toFixed(2)

function load() {
  return run(async () => {
    rows.value = await certificates.list({
      page: pager.value.page, size: pager.value.size,
      type: filters.value.type || undefined, keyword: filters.value.keyword.trim(),
    })
  })
}

function search() {
  pager.value.page = 1
  load()
}

async function openPreview(row) {
  previewVisible.value = true
  preview.value = row
  detailError.value = ''
  detailLoading.value = true
  try {
    preview.value = await certificates.detail(row.certificateNo)
  } catch (err) {
    detailError.value = err.message || '加载证书详情失败'
  } finally {
    detailLoading.value = false
  }
}

function printCertificate() {
  window.print()
}

onMounted(load)
</script>

<template>
  <section class="panel certificates">
    <div class="heading">
      <div>
        <h1>{{ student ? '我的证书' : '证书管理' }}</h1>
        <p class="muted">{{ activeGrant.orgName }} · 汇总公益实践与在线课程证书，支持预览与打印保存 PDF</p>
      </div>
      <el-button :loading="pending" @click="load">刷新</el-button>
    </div>
    <form class="filters" @submit.prevent="search">
      <label>证书类型
        <select v-model="filters.type" class="field">
          <option value="">全部类型</option>
          <option value="PRACTICE">公益实践证书</option>
          <option value="COURSE">在线课程证书</option>
        </select>
      </label>
      <label>关键字
        <input v-model="filters.keyword" class="field" placeholder="证书编号 / 姓名 / 学号 / 项目或课程名称" />
      </label>
      <el-button native-type="submit" type="primary" :loading="pending">查询</el-button>
    </form>
    <p v-if="error" role="alert" class="error">{{ error }}</p>
    <div class="table-wrap">
      <table class="data-table">
        <thead>
          <tr>
            <th>证书编号</th><th>类型</th><th>学生</th><th>学号</th><th>项目/课程</th>
            <th>时长</th><th>成绩</th><th>颁发时间</th><th>状态</th><th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in rows.records" :key="row.certificateNo">
            <td>{{ row.certificateNo }}</td>
            <td>{{ typeNames[row.type] || row.type }}</td>
            <td>{{ row.studentName }}</td>
            <td>{{ row.studentNo || '—' }}</td>
            <td>{{ row.title }}</td>
            <td>{{ hours(row.hours) }} 小时</td>
            <td>{{ row.score ?? '—' }}</td>
            <td>{{ short(row.issuedAt) }}</td>
            <td><span class="badge" :class="{ revoked: !row.valid }">{{ row.valid ? '有效' : '已撤回' }}</span></td>
            <td><el-button text type="primary" @click="openPreview(row)">预览</el-button></td>
          </tr>
          <tr v-if="!rows.records.length">
            <td colspan="10" class="empty">{{ pending ? '正在加载…' : '没有符合条件的证书' }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <div class="pager">
      <span class="muted">共 {{ rows.total }} 份</span>
      <el-button :disabled="pending || pager.page <= 1" @click="pager.page--; load()">上一页</el-button>
      <span>第 {{ pager.page }} 页</span>
      <el-button :disabled="pending || pager.page * pager.size >= rows.total"
        @click="pager.page++; load()">下一页</el-button>
    </div>

    <el-dialog v-model="previewVisible" title="证书预览" width="min(720px, 94vw)">
      <p v-if="detailLoading" role="status">正在加载证书…</p>
      <p v-else-if="detailError" class="error" role="alert">{{ detailError }}</p>
      <template v-else-if="preview">
        <article class="certificate-sheet" :class="{ revoked: !preview.valid }">
          <p class="issuer">{{ preview.issuer }}</p>
          <h2>{{ typeNames[preview.type] || '证书' }}</h2>
          <p class="body">
            兹证明 <strong>{{ preview.studentName }}</strong>（学号：{{ preview.studentNo || '未登记' }}）
            完成「{{ preview.title }}」，获得公益时长 <strong>{{ hours(preview.hours) }} 小时</strong>。
          </p>
          <dl class="meta">
            <div><dt>证书编号</dt><dd>{{ preview.certificateNo }}</dd></div>
            <div><dt>颁发时间</dt><dd>{{ short(preview.issuedAt) }}</dd></div>
            <div v-if="preview.score != null"><dt>课程成绩</dt><dd>{{ preview.score }} 分</dd></div>
            <div><dt>证书状态</dt><dd>{{ preview.valid ? '有效' : `已撤回（${short(preview.revokedAt)}）` }}</dd></div>
          </dl>
          <p class="seal">颁发单位：{{ preview.issuer }}</p>
          <p v-if="!preview.valid" class="notice">该证书已撤回，仅作历史记录查看，不再作为有效证明。</p>
        </article>
        <div class="actions">
          <el-button @click="previewVisible = false">关闭</el-button>
          <el-button v-if="preview.valid" type="primary" @click="printCertificate">打印 / 另存 PDF</el-button>
        </div>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.certificates { overflow-wrap: anywhere; }
.filters { display: flex; flex-wrap: wrap; gap: 12px; align-items: end; margin: 14px 0; }
.filters .field { display: block; margin-top: 6px; min-width: 200px; }
.table-wrap { overflow-x: auto; }
.data-table { width: 100%; border-collapse: collapse; font-size: 14px; }
.data-table th, .data-table td { padding: 10px 8px; border-bottom: 1px solid var(--line); text-align: left; white-space: nowrap; }
.data-table th { color: var(--subtle); font-weight: 600; }
.pager { display: flex; align-items: center; gap: 12px; margin-top: 14px; flex-wrap: wrap; }
.badge.revoked { background: #f3f4f6; color: #6b7280; }
.certificate-sheet { border: 6px double #2b8a7c; border-radius: 8px; padding: 34px 38px; text-align: center; background: #fffef9; }
.certificate-sheet.revoked { filter: grayscale(0.8); }
.issuer { color: var(--subtle); letter-spacing: 3px; margin: 0; }
.certificate-sheet h2 { margin: 12px 0 24px; font-size: 26px; color: #12554e; letter-spacing: 4px; }
.certificate-sheet .body { font-size: 16px; line-height: 2; text-align: left; text-indent: 2em; }
.meta { display: grid; grid-template-columns: repeat(auto-fit, minmax(170px, 1fr)); gap: 10px; margin: 24px 0 0; text-align: left; }
.meta dt { color: var(--subtle); font-size: 12px; }
.meta dd { margin: 2px 0 0; font-weight: 600; }
.seal { margin-top: 24px; text-align: right; color: #12554e; font-weight: 600; }
.actions { display: flex; justify-content: flex-end; gap: 10px; margin-top: 16px; }
@media print {
  :global(.topbar), :global(.content > *:not(.certificates)), .heading, .filters, .table-wrap, .pager, .actions { display: none !important; }
  .certificate-sheet { border-color: #000; }
}
</style>