<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { archive, orgs } from '../api'
import { activeGrant, useAction } from '../session'
import { buildOrgTree, orgRows } from '../management'

const student = computed(() => activeGrant.value?.roleCode === 'STUDENT')
const { run, pending, error } = useAction()
const detailError = ref('')
const detailLoading = ref(false)
const me = ref(null)
const page = ref({ total: 0, records: [] })
const filters = ref({ orgId: null, keyword: '' })
const pager = ref({ page: 1, size: 10 })
const orgOptions = ref([])
const detail = ref(null)
const dialogVisible = ref(false)

const kindNames = { PRACTICE: '公益实践', EXTERNAL: '第三方活动', COURSE: '在线课程' }
const short = value => value?.replace('T', ' ').slice(0, 16) || '—'
const hours = value => Number(value || 0).toFixed(2)

function loadOrgs() {
  return run(async () => {
    const tree = await orgs.tree()
    orgOptions.value = orgRows(buildOrgTree(tree))
  })
}

function loadMe() {
  return run(async () => { me.value = await archive.me() })
}

function loadPage() {
  return run(async () => {
    page.value = await archive.students({
      page: pager.value.page, size: pager.value.size,
      orgId: filters.value.orgId || undefined, keyword: filters.value.keyword.trim(),
    })
  })
}

function search() {
  pager.value.page = 1
  loadPage()
}

async function openDetail(row) {
  dialogVisible.value = true
  detail.value = null
  detailError.value = ''
  detailLoading.value = true
  try {
    detail.value = await archive.student(row.id)
  } catch (err) {
    detailError.value = err.message || '加载档案详情失败'
  } finally {
    detailLoading.value = false
  }
}

function exportExcel() {
  run(async () => {
    const blob = await archive.export({
      orgId: filters.value.orgId || undefined, keyword: filters.value.keyword.trim(),
    })
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = '学生公益档案.xlsx'
    link.click()
    setTimeout(() => URL.revokeObjectURL(link.href), 1000)
    ElMessage.success('档案已导出')
  })
}

onMounted(() => {
  if (student.value) loadMe()
  else {
    loadOrgs()
    loadPage()
  }
})
</script>

<template>
  <section v-if="student" class="panel archive">
    <div class="heading">
      <div>
        <h1>我的公益档案</h1>
        <p class="muted">{{ activeGrant.orgName }} · 实践、第三方活动与课程时长统一汇总</p>
      </div>
      <el-button :loading="pending" @click="loadMe">刷新</el-button>
    </div>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-else-if="!me && !pending" class="empty">正在加载档案…</p>
    <template v-if="me">
      <dl class="profile">
        <div><dt>姓名</dt><dd>{{ me.student.realName }}</dd></div>
        <div><dt>学号</dt><dd>{{ me.student.studentNo || '未登记' }}</dd></div>
        <div><dt>学校</dt><dd>{{ me.student.schoolName || '—' }}</dd></div>
        <div><dt>学院</dt><dd>{{ me.student.collegeName || '—' }}</dd></div>
        <div><dt>班级</dt><dd>{{ me.student.className }}</dd></div>
        <div><dt>专业</dt><dd>{{ me.student.major || '未登记' }}</dd></div>
        <div><dt>年级</dt><dd>{{ me.student.grade || '未登记' }}</dd></div>
        <div><dt>入学年份</dt><dd>{{ me.student.enrollmentYear || '未登记' }}</dd></div>
        <div><dt>学籍状态</dt><dd>{{ me.student.schoolStatus === 'IN_SCHOOL' ? '在校' : '离校' }}</dd></div>
      </dl>
      <dl class="summary">
        <div><dt>公益时长合计</dt><dd>{{ hours(me.summary.totalHours) }} h</dd></div>
        <div><dt>公益实践</dt><dd>{{ hours(me.summary.practiceHours) }} h</dd></div>
        <div><dt>第三方活动</dt><dd>{{ hours(me.summary.externalHours) }} h</dd></div>
        <div><dt>在线课程</dt><dd>{{ hours(me.summary.courseHours) }} h</dd></div>
        <div><dt>证书数量</dt><dd>{{ me.summary.certificateCount }} 份</dd></div>
      </dl>

      <h2>公益实践记录</h2>
      <p v-if="!me.practiceRecords.length" class="empty">暂无已通过审核的公益实践记录。</p>
      <div v-for="r in me.practiceRecords" :key="`p-${r.id}`" class="row">
        <span class="badge">公益实践</span>
        <span>{{ r.title }}</span>
        <span class="muted">{{ hours(r.hours) }} 小时 · 证书 {{ r.certificateNo }}</span>
        <time class="muted">{{ short(r.issuedAt) }}</time>
      </div>

      <h2>第三方活动记录</h2>
      <p v-if="!me.externalRecords.length" class="empty">暂无第三方导入的公益活动记录。</p>
      <div v-for="r in me.externalRecords" :key="`e-${r.id}`" class="row">
        <span class="badge">第三方</span>
        <span>{{ r.activityName }}</span>
        <span class="muted">{{ hours(r.hours) }} 小时 · 来源 {{ r.externalSource }}</span>
        <time class="muted">{{ short(r.completedAt) }}</time>
      </div>

      <h2>在线课程学习与成绩记录</h2>
      <p v-if="!me.courseRecords.length" class="empty">暂无已通过的在线课程记录。</p>
      <div v-for="r in me.courseRecords" :key="`c-${r.id}`" class="row">
        <span class="badge">{{ r.revokedAt ? '已撤回' : '在线课程' }}</span>
        <span>{{ r.title }}</span>
        <span class="muted">{{ hours(r.hours) }} 小时 · 成绩 {{ r.score ?? '—' }} · 证书 {{ r.certificateNo }}</span>
        <time class="muted">{{ short(r.issuedAt) }}</time>
      </div>
    </template>
  </section>

  <section v-else class="panel archive">
    <div class="heading">
      <div>
        <h1>学生档案</h1>
        <p class="muted">{{ activeGrant.orgName }} · 按组织范围查询学生公益档案，可导出 Excel</p>
      </div>
      <div class="module-buttons">
        <el-button :loading="pending" @click="loadPage">刷新</el-button>
        <el-button type="primary" :loading="pending" @click="exportExcel">导出 Excel</el-button>
      </div>
    </div>
    <form class="filters" @submit.prevent="search">
      <label>组织范围
        <select v-model="filters.orgId" class="field">
          <option :value="null">全部可见范围</option>
          <option v-for="org in orgOptions" :key="org.id" :value="org.id">{{ org.path }}</option>
        </select>
      </label>
      <label>姓名 / 学号
        <input v-model="filters.keyword" class="field" placeholder="输入姓名或学号" />
      </label>
      <el-button native-type="submit" type="primary" :loading="pending">查询</el-button>
    </form>
    <p v-if="error" role="alert" class="error">{{ error }}</p>
    <div class="table-wrap">
      <table class="data-table">
        <thead>
          <tr>
            <th>姓名</th><th>学号</th><th>学校</th><th>学院</th><th>班级</th>
            <th>实践时长</th><th>第三方时长</th><th>课程时长</th><th>合计时长</th><th>证书数</th><th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in page.records" :key="row.id">
            <td>{{ row.realName }}</td>
            <td>{{ row.studentNo || '—' }}</td>
            <td>{{ row.schoolName || '—' }}</td>
            <td>{{ row.collegeName || '—' }}</td>
            <td>{{ row.className }}</td>
            <td>{{ hours(row.practiceHours) }}</td>
            <td>{{ hours(row.externalHours) }}</td>
            <td>{{ hours(row.courseHours) }}</td>
            <td><strong>{{ hours(row.totalHours) }}</strong></td>
            <td>{{ row.practiceCount + row.courseCount }}</td>
            <td><el-button text type="primary" @click="openDetail(row)">查看档案</el-button></td>
          </tr>
          <tr v-if="!page.records.length">
            <td colspan="11" class="empty">{{ pending ? '正在加载…' : '没有符合条件的学生档案' }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <div class="pager">
      <span class="muted">共 {{ page.total }} 人</span>
      <el-button :disabled="pending || pager.page <= 1" @click="pager.page--; loadPage()">上一页</el-button>
      <span>第 {{ pager.page }} 页</span>
      <el-button :disabled="pending || pager.page * pager.size >= page.total"
        @click="pager.page++; loadPage()">下一页</el-button>
    </div>

    <el-dialog v-model="dialogVisible" title="学生公益档案" width="min(860px, 94vw)">
      <p v-if="detailLoading" role="status">正在加载档案…</p>
      <p v-else-if="detailError" class="error" role="alert">{{ detailError }}</p>
      <template v-else-if="detail">
        <dl class="profile compact">
          <div><dt>姓名</dt><dd>{{ detail.student.realName }}</dd></div>
          <div><dt>学号</dt><dd>{{ detail.student.studentNo || '未登记' }}</dd></div>
          <div><dt>学校</dt><dd>{{ detail.student.schoolName || '—' }}</dd></div>
          <div><dt>学院</dt><dd>{{ detail.student.collegeName || '—' }}</dd></div>
          <div><dt>班级</dt><dd>{{ detail.student.className }}</dd></div>
          <div><dt>专业</dt><dd>{{ detail.student.major || '未登记' }}</dd></div>
          <div><dt>年级</dt><dd>{{ detail.student.grade || '未登记' }}</dd></div>
          <div><dt>入学年份</dt><dd>{{ detail.student.enrollmentYear || '未登记' }}</dd></div>
        </dl>
        <dl class="summary compact">
          <div><dt>合计时长</dt><dd>{{ hours(detail.summary.totalHours) }} h</dd></div>
          <div><dt>公益实践</dt><dd>{{ hours(detail.summary.practiceHours) }} h</dd></div>
          <div><dt>第三方</dt><dd>{{ hours(detail.summary.externalHours) }} h</dd></div>
          <div><dt>在线课程</dt><dd>{{ hours(detail.summary.courseHours) }} h</dd></div>
          <div><dt>证书</dt><dd>{{ detail.summary.certificateCount }} 份</dd></div>
        </dl>
        <h3>公益实践记录</h3>
        <p v-if="!detail.practiceRecords.length" class="empty">暂无记录</p>
        <div v-for="r in detail.practiceRecords" :key="`dp-${r.id}`" class="row">
          <span>{{ r.title }}</span>
          <span class="muted">{{ hours(r.hours) }} 小时 · {{ r.certificateNo }}</span>
          <time class="muted">{{ short(r.issuedAt) }}</time>
        </div>
        <h3>第三方活动记录</h3>
        <p v-if="!detail.externalRecords.length" class="empty">暂无记录</p>
        <div v-for="r in detail.externalRecords" :key="`de-${r.id}`" class="row">
          <span>{{ r.activityName }}（{{ r.externalSource }}）</span>
          <span class="muted">{{ hours(r.hours) }} 小时</span>
          <time class="muted">{{ short(r.completedAt) }}</time>
        </div>
        <h3>在线课程学习与成绩记录</h3>
        <p v-if="!detail.courseRecords.length" class="empty">暂无记录</p>
        <div v-for="r in detail.courseRecords" :key="`dc-${r.id}`" class="row">
          <span class="badge" :class="{ revoked: r.revokedAt }">{{ r.revokedAt ? '已撤回' : kindNames.COURSE }}</span>
          <span>{{ r.title }}</span>
          <span class="muted">{{ hours(r.hours) }} 小时 · 成绩 {{ r.score ?? '—' }} · {{ r.certificateNo }}</span>
          <time class="muted">{{ short(r.issuedAt) }}</time>
        </div>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.archive { overflow-wrap: anywhere; }
.profile { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: 12px 18px; margin: 18px 0 0; }
.profile.compact { margin-top: 0; }
.profile dt { color: var(--subtle); font-size: 13px; }
.profile dd { margin: 2px 0 0; font-weight: 600; }
.summary { display: grid; grid-template-columns: repeat(auto-fit, minmax(130px, 1fr)); gap: 14px; margin: 18px 0; }
.summary div { border-left: 3px solid #91cfc4; padding-left: 12px; }
.summary dt { color: var(--subtle); font-size: 13px; }
.summary dd { margin: 4px 0 0; color: #12554e; font-size: 24px; font-weight: 650; font-variant-numeric: tabular-nums; }
.summary.compact dd { font-size: 19px; }
.filters { display: grid; grid-template-columns: repeat(auto-fit, minmax(190px, 1fr)); gap: 12px; align-items: end; margin: 14px 0; }
.filters .field { display: block; margin-top: 6px; width: 100%; }
.table-wrap { overflow-x: auto; }
.data-table { width: 100%; border-collapse: collapse; font-size: 14px; }
.data-table th, .data-table td { padding: 10px 8px; border-bottom: 1px solid var(--line); text-align: left; white-space: nowrap; }
.data-table th { color: var(--subtle); font-weight: 600; }
.pager { display: flex; align-items: center; gap: 12px; margin-top: 14px; flex-wrap: wrap; }
.badge.revoked { background: #f3f4f6; color: #6b7280; }
h2 { margin: 22px 0 8px; font-size: 17px; }
h3 { margin: 16px 0 6px; font-size: 15px; }
</style>