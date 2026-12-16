<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElDialog, ElMessage } from 'element-plus'
import 'element-plus/es/components/dialog/style/css'
import { ArrowDown, ArrowRight, Refresh } from '@element-plus/icons-vue'
import { orgs } from '../api'
import { activeGrant, useAction } from '../session'
import { buildOrgTree, childTypes, orgNames, orgRows } from '../management'

const roots = ref([])
const collapsed = ref(new Set())
const rows = computed(() => orgRows(roots.value, collapsed.value))
const allRows = computed(() => orgRows(roots.value))
const { pending, error, run } = useAction()

function load() {
  return run(async () => {
    roots.value = buildOrgTree(await orgs.tree())
  })
}
onMounted(load)

function toggle(id) {
  if (collapsed.value.has(id)) collapsed.value.delete(id)
  else collapsed.value.add(id)
}

const visible = ref(false)
const target = ref(null)
const parent = ref(null)
const form = ref({})
const { pending: saving, error: saveError, run: save } = useAction()
const title = computed(() => target.value
  ? `编辑${orgNames[target.value.orgType]}`
  : `新增${orgNames[childTypes[parent.value?.orgType]] || '组织'}`)

// 原学院的 parentId 就是学校 ID。必须与原学院比较，不能跟随下拉框的新值
// 重新计算候选范围；学院管理员的列表中只会出现本学院。
const colleges = computed(() => allRows.value.filter(node =>
  node.orgType === 'COLLEGE' && node.status === 'ACTIVE' && node.parentId === parent.value?.parentId,
))

function open(parentNode, node = null) {
  parent.value = parentNode
  target.value = node
  form.value = { parentId: parentNode.id, orgCode: node?.orgCode || '', orgName: node?.orgName || '' }
  saveError.value = ''
  visible.value = true
}

function edit(node) {
  const currentParent = allRows.value.find(row => row.id === node.parentId)
  if (currentParent) open(currentParent, node)
}

async function submit() {
  const { parentId, orgCode, orgName } = form.value
  if (!/^[A-Za-z0-9_-]{1,64}$/.test(orgCode.trim())) {
    saveError.value = '编码须为 1–64 位字母、数字、下划线或短横线'
    return
  }
  if (!orgName.trim() || [...orgName.trim()].length > 100) {
    saveError.value = '组织名称须为 1–100 个字符'
    return
  }
  const data = { parentId, orgCode: orgCode.trim(), orgName: orgName.trim() }
  const done = await save(async () => {
    if (target.value) await orgs.update(target.value.id, data)
    else await orgs.create(data)
  })
  if (!done) return
  ElMessage.success(`${title.value}成功`)
  visible.value = false
  // 写入与重查独立处理，避免查询失败时误导用户再次提交。换院后展开新父级。
  collapsed.value.delete(parentId)
  await load()
}
</script>

<template>
  <section class="panel">
    <div class="heading">
      <div>
        <h1>组织架构</h1>
        <p class="muted">{{ activeGrant.orgName }} · 仅可维护当前授权范围内的下级组织</p>
      </div>
      <el-button :icon="Refresh" :loading="pending" :disabled="saving" @click="load">刷新</el-button>
    </div>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-else-if="!rows.length" class="empty" role="status">{{ pending ? '正在加载组织…' : '暂无组织' }}</p>
    <ul v-if="rows.length" class="tree">
      <li v-for="node in rows" :key="node.id" class="row" :style="{ '--depth': node.depth }">
        <button v-if="node.children.length" class="toggle" type="button" :aria-expanded="!collapsed.has(node.id)"
          :aria-label="`${collapsed.has(node.id) ? '展开' : '收起'}${node.orgName}`" @click="toggle(node.id)">
          <component :is="collapsed.has(node.id) ? ArrowRight : ArrowDown" aria-hidden="true" />
        </button>
        <span v-else class="leaf" aria-hidden="true"></span>
        <div class="node">
          <strong>{{ node.orgName }}</strong>
          <p class="muted">{{ orgNames[node.orgType] }} · {{ node.orgCode }}</p>
        </div>
        <span v-if="node.status !== 'ACTIVE'" class="badge danger">已停用</span>
        <div v-else class="commands">
          <el-button v-if="childTypes[node.orgType]" type="primary" link :disabled="pending"
            @click="open(node)">新增{{ orgNames[childTypes[node.orgType]] }}</el-button>
          <el-button v-if="node.depth > 0 && node.id !== activeGrant.orgId" link type="primary"
            :disabled="pending" @click="edit(node)">{{ node.orgType === 'CLASS' && activeGrant.roleCode !== 'COLLEGE_ADMIN' ? '编辑 / 换院' : '编辑' }}</el-button>
        </div>
      </li>
    </ul>
  </section>

  <el-dialog v-model="visible" :title="title" width="min(460px, 92vw)" destroy-on-close align-center
    :close-on-click-modal="false" :close-on-press-escape="!saving" :show-close="!saving">
    <form v-if="parent" @submit.prevent="submit">
      <template v-if="target?.orgType === 'CLASS' && colleges.length > 1">
        <label for="college">所属学院</label>
        <select id="college" v-model="form.parentId" class="field" :disabled="saving">
          <option v-for="item in colleges" :key="item.id" :value="item.id">{{ item.path }}</option>
        </select>
        <p v-if="form.parentId !== parent.id" class="notice">换院将调整班级归属，班级编号和历史关联保留。</p>
      </template>
      <p v-else class="muted">上级组织：{{ parent.path }}</p>
      <label for="org-code">组织编码</label>
      <el-input id="org-code" v-model="form.orgCode" :disabled="saving" placeholder="同一上级内唯一，最多 64 位" />
      <label for="org-name">组织名称</label>
      <el-input id="org-name" v-model="form.orgName" :disabled="saving" placeholder="请输入组织名称" />
      <p v-if="saveError" role="alert" class="error">{{ saveError }}</p>
      <div class="actions">
        <el-button :disabled="saving" @click="visible = false">取消</el-button>
        <el-button type="primary" native-type="submit" :loading="saving">保存</el-button>
      </div>
    </form>
  </el-dialog>
</template>

<style scoped>
.tree { padding: 0; margin: 24px 0 0; list-style: none; }
.row { padding-left: calc(var(--depth) * 30px); gap: 10px; }
.toggle, .leaf { display: grid; place-items: center; width: 28px; height: 28px; flex-shrink: 0; }
.toggle { color: var(--el-color-primary); border: 0; border-radius: 6px; background: #edf6f4; cursor: pointer; }
.toggle svg { width: 15px; }
.leaf::before { content: ""; width: 7px; height: 7px; border-radius: 50%; background: #8bbdb5; }
.node { flex: 1; overflow-wrap: anywhere; }
.node p { font-size: 13px; }
.commands { display: flex; flex-wrap: wrap; gap: 8px; justify-content: flex-end; }
.commands .el-button { margin: 0; }
@media (max-width: 600px) {
  .row { padding-left: calc(var(--depth) * 10px); gap: 6px; }
  .commands { flex-direction: column; align-items: flex-end; }
}
</style>
