<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
import { activeGrant, canManageDirectory, identity, useAction } from '../session'
import { orgs, http } from '../api'
import ReviewButtons from './ReviewButtons.vue'

// 公共外壳只提供列表、班级选择、草稿和审核操作。各方向通过插槽提供独立业务表单和详情。
const props = defineProps({
  title: String, noun: String, endpoint: String, draft: Function, records: Function, summary: Function,
  filterFn: Function, hoursLabel: { type: String, default: '公益时长（小时）' },
})
const { run, pending, error } = useAction()
const route = useRoute()
const student = computed(() => activeGrant.value?.roleCode === 'STUDENT')
const items = ref([])
const classes = ref([])
const scopeOrgs = ref([])
const selectedId = ref(null)
const current = computed(() => items.value.find(item => item.id === selectedId.value))
const owner = computed(() => current.value?.creatorId === identity.value?.id)
const form = ref(null)
const editing = ref(null)
const keyword = ref('')
const mine = ref(false)
const statuses = {
  DRAFT: '草稿', PENDING: '待审批', REJECTED: '已驳回', PUBLISHED: '已发布', OPEN: '已开放', ARCHIVED: '已归档',
  CANCELLED: '已取消', TERMINATED: '已终止',
}
const filtered = computed(() => items.value.filter(item =>
  (!mine.value || props.records(item).length) && item.title.includes(keyword.value.trim())
  && (!props.filterFn || props.filterFn(item))))
watch(filtered, list => {
  if (list.length && !list.some(item => item.id === selectedId.value)) selectedId.value = list[0].id
})
const awards = computed(() => items.value.flatMap(props.records).filter(row => row.certificateNo))
const total = computed(() => Number(awards.value.reduce((sum, item) => sum + Number(item.awardedHours), 0).toFixed(2)))

async function reload(id = selectedId.value) {
  const data = await http.get(props.endpoint)
  items.value = data
  // 站内消息通过 projectId / courseId 直达对应业务详情。
  const deepId = Number(route.query.projectId || route.query.courseId || 0)
  if (!data.some(item => item.id === id) && data.some(item => item.id === deepId)) id = deepId
  selectedId.value = data.some(item => item.id === id) ? id : filtered.value[0]?.id
}

function refresh() {
  return run(async () => {
    if (!student.value) {
      const tree = await orgs.tree()
      const byId = new Map(tree.map(node => [node.id, node]))
      scopeOrgs.value = tree.filter(node => node.status === 'ACTIVE').map(node => ({
        id: node.id, type: node.orgType, name: node.orgName,
      }))
      classes.value = tree.filter(node => node.orgType === 'CLASS' && node.status === 'ACTIVE').map(node => {
        const college = byId.get(node.parentId)
        const school = byId.get(college?.parentId)
        return { id: node.id, name: [school, college, node].filter(Boolean).map(o => o.orgName).join(' / ') }
      })
    }
    await reload()
  })
}
onMounted(refresh)

function start(item) {
  editing.value = item?.id
  form.value = {
    classId: item?.classId ?? classes.value[0]?.id, title: item?.title ?? '',
    description: item?.description ?? '', hours: item?.hours ?? 1, ...props.draft(item),
  }
  if ('scopeOrgId' in form.value && form.value.scopeOrgId == null) {
    form.value.scopeOrgId = form.value.classId
  }
  error.value = ''
}

function selectClass() {
  if (form.value && 'scopeOrgId' in form.value) form.value.scopeOrgId = form.value.classId
}

function save() {
  run(async () => {
    const saved = editing.value
      ? await http.put(`${props.endpoint}/${editing.value}`, form.value)
      : await http.post(props.endpoint, form.value)
    form.value = null
    keyword.value = ''
    mine.value = false
    ElMessage.success('草稿已保存，可提交审批')
    await reload(saved.id)
  })
}

// 写操作完成后重新加载服务器数据，避免本地猜测成绩、证书和状态。失败时保留输入。
function act(path, data = {}) {
  const id = selectedId.value
  return run(async () => {
    await http.post(`${props.endpoint}/${id}/${path}`, data)
    ElMessage.success('操作成功')
    await reload(id)
  })
}

function filter() {
  selectedId.value = filtered.value[0]?.id
}

// 导出前重新拉取数据，避免导出已失效的授权范围。仅选择必要的档案字段，不携带答卷和成果正文。
function exportAwards() {
  run(async () => {
    await reload()
    const rows = [[props.noun + '名称', '学生姓名', '公益时长（小时）', '证书编号', '发放时间']]
    for (const item of filtered.value) {
      for (const r of props.records(item)) {
        if (r.certificateNo) rows.push([item.title, r.studentName, r.awardedHours, r.certificateNo, r.issuedAt.replace('T', ' ')])
      }
    }
    if (rows.length === 1) return ElMessage.info('当前筛选范围没有已发放的时长')
    // 把名称当作文本，避免表格软件自动将用户输入识别为公式。
    const quote = value => {
      const text = String(value).replaceAll('"', '""')
      return `"${/^\s*[=+@-]/.test(text) ? "'" : ''}${text}"`
    }
    const csv = rows.map(row => row.map(quote).join(',')).join('\r\n')
    const link = document.createElement('a')
    link.href = URL.createObjectURL(new Blob(['\ufeff', csv], { type: 'text/csv;charset=utf-8' }))
    link.download = `${props.title}时长明细.csv`
    link.click()
    setTimeout(() => URL.revokeObjectURL(link.href), 1000)
  })
}
</script>

<template>
  <section class="panel module-board">
    <div class="heading">
      <div>
        <h1>{{ title }}</h1>
        <p class="muted">{{ activeGrant.orgName }} · {{ student ? '我的档案' : '当前范围' }} ·
          已发证 {{ awards.length }} 份 · 累计 {{ total }} 小时</p>
      </div>
      <div v-if="!form" class="module-buttons">
        <el-button :icon="Refresh" :loading="pending" @click="refresh">刷新</el-button>
        <el-button :disabled="pending || !awards.length" @click="exportAwards">导出时长明细</el-button>
        <el-button v-if="!student" type="primary" :icon="Plus" :disabled="pending || !classes.length"
          @click="start()">新建{{ noun }}</el-button>
      </div>
    </div>
    <p v-if="error" role="alert" class="error">{{ error }}</p>
    <p v-if="!student && !pending && !error && !classes.length" class="notice">当前范围没有可用班级，请先维护组织架构。</p>
    <form v-if="form" @submit.prevent="save">
      <h2>{{ editing ? '编辑' : '新建' }}{{ noun }}</h2>
      <div class="module-fields">
        <label>所属班级
          <select class="field" v-model="form.classId" :disabled="!!editing" required @change="selectClass">
            <option v-for="c in classes" :key="c.id" :value="c.id">{{ c.name }}</option>
          </select>
        </label>
        <label>{{ noun }}名称<input class="field" v-model.trim="form.title" required maxlength="100" /></label>
        <label>{{ hoursLabel }}<input class="field" v-model.number="form.hours" type="number" min="0.01"
          max="9999.99" step="0.01" required /></label>
      </div>
      <label>{{ noun }}说明<textarea class="field" v-model.trim="form.description" required maxlength="2000" /></label>
      <slot name="fields" :form="form" :editing-id="editing" :scope-orgs="scopeOrgs" />
      <div class="module-buttons">
        <el-button :disabled="pending" @click="form = null; error = ''">取消</el-button>
        <el-button type="primary" native-type="submit" :loading="pending">保存草稿</el-button>
      </div>
    </form>
    <div v-else class="board-grid">
      <aside>
        <el-input v-model="keyword" :placeholder="`搜索${noun}名称`" :aria-label="`搜索${noun}`"
          clearable :disabled="pending" @input="filter" />
        <label v-if="student"><input type="checkbox" v-model="mine" :disabled="pending" @change="filter" /> 只看我参加的</label>
        <slot name="filters" :filter="filter" :pending="pending" />
        <p v-if="!filtered.length" class="empty">{{ pending ? '正在加载…' : `暂无匹配的${noun}` }}</p>
        <button v-for="item in filtered" :key="item.id" class="module-tab" :class="{ selected: item.id === selectedId }"
          :disabled="pending" @click="selectedId = item.id; error = ''">
          <strong>{{ item.title }}</strong>
          <span>{{ statuses[item.status] }} · {{ summary(item, student) }}</span>
        </button>
      </aside>
      <article v-if="current" :key="current.id">
        <div class="heading">
          <h2>{{ current.title }}</h2>
          <span class="badge">{{ statuses[current.status] }}</span>
        </div>
        <slot name="meta" :item="current">
          <p class="muted">{{ current.className }} · 开放范围：{{ current.scopeOrgName || current.className }} · {{ current.hours }} 小时</p>
        </slot>
        <p class="module-copy">{{ current.description }}</p>
        <p v-if="current.reason" class="notice">原因：{{ current.reason }}</p>
        <div v-if="!student && owner && ['DRAFT', 'REJECTED'].includes(current.status)" class="module-buttons">
          <el-button :disabled="pending" @click="start(current)">编辑</el-button>
          <el-button type="primary" :disabled="pending" @click="act('submit-review')">提交审批</el-button>
        </div>
        <template v-if="current.status === 'PENDING'">
          <ReviewButtons v-if="!owner && canManageDirectory" :pending="pending" @decide="act('review', $event)" />
          <p v-else class="notice">等待其他有权限的管理员审批。</p>
        </template>
        <slot :item="current" :student="student" :owner="owner" :act="act" :pending="pending"
          :scope-orgs="scopeOrgs" :reload="() => run(() => reload())" />
      </article>
      <p v-else-if="!pending && !error" class="empty">
        {{ student ? `开放的${noun}会在这里展示。` : `新建${noun}并保存草稿，即可提交审批。` }}
      </p>
    </div>
  </section>
</template>

<style>
.module-board { overflow-wrap: anywhere; }
.module-board h2 { margin: 18px 0 8px; }
.module-board h3 { margin: 10px 0; font-size: 16px; }
.module-board .field { display: block; margin-top: 6px; font-weight: normal; }
.module-board textarea.field { min-height: 92px; padding: 8px; resize: vertical; }
.module-board .error { position: sticky; top: 80px; padding: 10px; background: #fff1ee; z-index: 2; }
.module-fields { display: grid; grid-template-columns: repeat(auto-fit,minmax(min(210px,100%),1fr)); gap: 0 16px; }
.module-buttons { display: flex; gap: 10px; flex-wrap: wrap; align-items: center; margin: 12px 0; }
.module-buttons .el-button + .el-button { margin: 0; }
.module-block { margin-top: 18px; border-top: 1px solid var(--line); padding-top: 12px; }
.module-copy { white-space: pre-wrap; margin: 10px 0; }
.board-grid { display: grid; grid-template-columns: minmax(190px,27%) minmax(0,1fr); gap: 28px; margin-top: 24px; }
.board-grid aside { padding-right: 18px; border-right: 1px solid var(--line); }
.board-grid article > .heading h2 { margin-top: 0; }
.module-tab { width: 100%; color: var(--ink); display: grid; text-align: left; background: white;
  padding: 14px; border: none; border-radius: 9px; cursor: pointer; margin-top: 8px; overflow-wrap: anywhere; }
.module-tab span { color: var(--subtle); font-size: 14px; }
.module-tab:hover { background: #f4f8f7; }
.module-tab.selected { background: #e5f5f0; box-shadow: inset 3px 0 var(--el-color-primary); }
@media(max-width: 760px) {
  .board-grid { grid-template-columns: minmax(0,1fr); }
  .board-grid aside { border: 0; padding: 0; max-height: 240px; overflow-y: auto; }
}
</style>
