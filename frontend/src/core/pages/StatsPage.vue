<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { orgs, stats } from '../api'
import { activeGrant, useAction } from '../session'
import { buildOrgTree, orgRows } from '../management'

const { run, pending, error } = useAction()
const data = ref(null)
const orgId = ref(null)
const orgOptions = ref([])

const num = value => Number(value || 0)
const fixed = value => num(value).toFixed(2)
const percent = value => `${num(value).toFixed(1)}%`

const maxCollege = computed(() => Math.max(1, ...(data.value?.collegeRanking || []).map(item => num(item.value))))
const line = computed(() => {
  const rows = data.value?.monthly || []
  if (!rows.length) return { points: '', area: '', marks: [], max: 0 }
  const width = 620, height = 180, left = 46, bottom = 28, top = 14
  const max = Math.max(1, ...rows.map(item => num(item.value)))
  const step = rows.length > 1 ? (width - left - 20) / (rows.length - 1) : 0
  const points = rows.map((item, index) => {
    const x = rows.length > 1 ? left + index * step : left + (width - left - 20) / 2
    const y = height - bottom - (num(item.value) / max) * (height - bottom - top)
    return { x: Number(x.toFixed(1)), y: Number(y.toFixed(1)), ...item }
  })
  const linePoints = points.map(p => `${p.x},${p.y}`).join(' ')
  const area = `${left},${height - bottom} ${linePoints} ${points[points.length - 1].x},${height - bottom}`
  return { points: linePoints, area, marks: points, max, width, height, left, bottom, top }
})

function loadOrgs() {
  return run(async () => {
    orgOptions.value = orgRows(buildOrgTree(await orgs.tree()))
  })
}

function load() {
  return run(async () => {
    data.value = await stats.overview(orgId.value || undefined)
  })
}

function exportExcel() {
  run(async () => {
    const blob = await stats.export(orgId.value || undefined)
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = '统计分析报表.xlsx'
    link.click()
    setTimeout(() => URL.revokeObjectURL(link.href), 1000)
    ElMessage.success('统计报表已导出')
  })
}

onMounted(() => {
  loadOrgs()
  load()
})
</script>

<template>
  <section class="panel stats-page">
    <div class="heading">
      <div>
        <h1>统计分析</h1>
        <p class="muted">{{ activeGrant.orgName }} · 公益实践与在线课程统计</p>
      </div>
      <div class="module-buttons">
        <el-button :loading="pending" @click="load">刷新</el-button>
        <el-button type="primary" :loading="pending" @click="exportExcel">导出统计报表</el-button>
      </div>
    </div>
    <form class="filters" @submit.prevent="load">
      <label>统计范围
        <select v-model="orgId" class="field">
          <option :value="null">全部可见范围</option>
          <option v-for="org in orgOptions" :key="org.id" :value="org.id">{{ org.path }}</option>
        </select>
      </label>
      <el-button native-type="submit" type="primary" :loading="pending">统计</el-button>
    </form>
    <p v-if="error" role="alert" class="error">{{ error }}</p>
    <p v-else-if="!data && !pending" class="empty" role="status">正在加载统计数据…</p>

    <template v-if="data">
      <h2>公益实践</h2>
      <dl class="cards">
        <div><dt>项目总数</dt><dd>{{ data.practice.projectTotal }}</dd></div>
        <div><dt>实施中</dt><dd>{{ data.practice.published }}</dd></div>
        <div><dt>已归档</dt><dd>{{ data.practice.archived }}</dd></div>
        <div><dt>成果总数</dt><dd>{{ data.practice.resultCount }}</dd></div>
        <div><dt>覆盖学生</dt><dd>{{ data.practice.coveredStudents }} / {{ data.practice.studentCount }}</dd></div>
        <div><dt>学生参与率</dt><dd>{{ percent(data.practice.participationRate) }}</dd></div>
        <div><dt>公益时长合计</dt><dd>{{ fixed(data.practice.totalHours) }} h</dd></div>
        <div><dt>人均公益时长</dt><dd>{{ fixed(data.practice.avgHours) }} h</dd></div>
      </dl>
      <p class="muted">其中实践发放 {{ fixed(data.practice.practiceHours) }} 小时，第三方导入 {{ fixed(data.practice.externalHours) }} 小时。</p>

      <div class="charts">
        <article class="chart-card">
          <h3>学院公益时长排名</h3>
          <p v-if="!data.collegeRanking.length" class="empty">暂无已发放的公益时长</p>
          <div v-for="item in data.collegeRanking" :key="item.name" class="bar-row">
            <span class="bar-label">{{ item.name }}</span>
            <div class="bar-track"><i :style="{ width: `${Math.max(4, num(item.value) / maxCollege * 100)}%` }" /></div>
            <span class="bar-value">{{ fixed(item.value) }} h</span>
          </div>
        </article>
        <article class="chart-card">
          <h3>月度公益时长（近 12 个月）</h3>
          <p v-if="!line.marks.length" class="empty">暂无月度发放数据</p>
          <svg v-else :viewBox="`0 0 ${line.width} ${line.height}`" class="line-chart" role="img" aria-label="月度公益时长折线图">
            <line :x1="line.left" :y1="line.height - line.bottom" :x2="line.width - 20" :y2="line.height - line.bottom" class="axis" />
            <line :x1="line.left" :y1="line.top" :x2="line.left" :y2="line.height - line.bottom" class="axis" />
            <text :x="line.left - 6" :y="line.top + 4" text-anchor="end" class="tick">{{ line.max }}</text>
            <text :x="line.left - 6" :y="line.height - line.bottom + 4" text-anchor="end" class="tick">0</text>
            <polygon :points="line.area" class="area" />
            <polyline :points="line.points" class="poly" />
            <template v-for="mark in line.marks" :key="mark.month">
              <circle :cx="mark.x" :cy="mark.y" r="3.5" class="dot" />
              <title>{{ mark.month }}：{{ fixed(mark.value) }} 小时（{{ mark.count }} 份）</title>
            </template>
            <text :x="line.marks[0].x" :y="line.height - 8" text-anchor="start" class="tick">{{ line.marks[0].month }}</text>
            <text v-if="line.marks.length > 1" :x="line.marks[line.marks.length - 1].x"
              :y="line.height - 8" text-anchor="end" class="tick">{{ line.marks[line.marks.length - 1].month }}</text>
          </svg>
        </article>
      </div>

      <h2>在线课程</h2>
      <dl class="cards">
        <div><dt>课程总数</dt><dd>{{ data.course.courseTotal }}</dd></div>
        <div><dt>已开放</dt><dd>{{ data.course.openCount }}</dd></div>
        <div><dt>选课人数</dt><dd>{{ data.course.enrollCount }}</dd></div>
        <div><dt>开始学习</dt><dd>{{ data.course.startedCount }}</dd></div>
        <div><dt>完成人数</dt><dd>{{ data.course.completedCount }}</dd></div>
        <div><dt>考试人次</dt><dd>{{ data.course.examCount }}</dd></div>
        <div><dt>考试通过率</dt><dd>{{ percent(data.course.passRate) }}</dd></div>
        <div><dt>平均成绩</dt><dd>{{ fixed(data.course.avgScore) }}</dd></div>
        <div><dt>课程发放时长</dt><dd>{{ fixed(data.course.courseHours) }} h</dd></div>
        <div><dt>课程证书数</dt><dd>{{ data.course.certificates }}</dd></div>
      </dl>
    </template>
  </section>
</template>

<style scoped>
.stats-page { overflow-wrap: anywhere; }
.filters { display: flex; flex-wrap: wrap; gap: 12px; align-items: end; margin: 14px 0; }
.filters .field { display: block; margin-top: 6px; min-width: 260px; }
h2 { margin: 22px 0 10px; font-size: 18px; }
.cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(140px, 1fr)); gap: 14px; margin: 0; }
.cards div { border-left: 3px solid #91cfc4; padding-left: 12px; }
.cards dt { color: var(--subtle); font-size: 13px; }
.cards dd { margin: 4px 0 0; color: #12554e; font-size: 24px; font-weight: 650; font-variant-numeric: tabular-nums; }
.charts { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 380px), 1fr)); gap: 18px; margin-top: 18px; }
.chart-card { border: 1px solid var(--line); border-radius: 12px; padding: 16px; }
.chart-card h3 { margin: 0 0 12px; font-size: 16px; }
.bar-row { display: grid; grid-template-columns: 110px minmax(0, 1fr) 70px; align-items: center; gap: 10px; padding: 6px 0; font-size: 14px; }
.bar-label { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.bar-track { height: 12px; background: #eef5f4; border-radius: 999px; overflow: hidden; }
.bar-track i { display: block; height: 100%; background: linear-gradient(90deg, #56b8a8, #2b8a7c); border-radius: 999px; }
.bar-value { text-align: right; color: var(--subtle); font-variant-numeric: tabular-nums; }
.line-chart { width: 100%; height: auto; }
.axis { stroke: #cbd5e1; stroke-width: 1; }
.poly { fill: none; stroke: #2b8a7c; stroke-width: 2.5; stroke-linejoin: round; stroke-linecap: round; }
.area { fill: rgba(86, 184, 168, 0.18); stroke: none; }
.dot { fill: #fff; stroke: #2b8a7c; stroke-width: 2; }
.tick { fill: #64748b; font-size: 11px; }
</style>