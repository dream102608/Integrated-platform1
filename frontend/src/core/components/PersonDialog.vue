<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElDialog, ElMessage } from 'element-plus'
import { orgs, users } from '../api'
import { allowedRoles, passwordError, useAction } from '../session'
import { buildOrgTree, orgNames, orgRows, roleNames, roleOrgTypes, schoolStatuses } from '../management'

// 新增与导入使用相同的组织选择、初始密码规则；编辑仅允许改资料和学籍。
// 父级在关闭时销毁本组件，所以每次打开只处理一个目标、一次提交。
const props = defineProps({
  mode: { type: String, required: true },
  person: Object,
})
const emit = defineEmits(['closed', 'saved'])
const editing = props.mode === 'edit'
const importing = props.mode === 'import'
const title = { create: '新增人员', edit: '编辑人员', import: '导入学生' }[props.mode]
const visible = ref(true)
const file = ref(null)
const result = ref(null)
const form = reactive({
  username: '', realName: props.person?.realName || '', mobile: props.person?.mobile || '',
  roleCode: 'STUDENT', orgId: null, studentNo: '', schoolStatus: props.person?.schoolStatus,
  password: '',
})
const isStudent = computed(() => editing ? props.person.roleCodes.includes('STUDENT') : form.roleCode === 'STUDENT')
const orgType = computed(() => roleOrgTypes[form.roleCode])
const options = ref([])
const choices = computed(() => options.value.filter(org => org.orgType === orgType.value))
const { pending: loading, error: loadError, run: read } = useAction()
const { pending: saving, error, run } = useAction()

function loadOrgs() {
  return read(async () => {
    options.value = orgRows(buildOrgTree(await orgs.tree())).filter(node => node.status === 'ACTIVE')
  })
}
onMounted(() => {
  if (!editing) loadOrgs()
})

function validate() {
  if (!editing && !form.orgId) return `请选择所属${orgNames[orgType.value]}`
  if (!importing) {
    if (!form.realName.trim() || [...form.realName.trim()].length > 100) return '姓名须为 1–100 个字符'
    if (form.mobile.trim() && !/^1\d{10}$/.test(form.mobile.trim())) return '手机号须为以 1 开头的 11 位数字'
    if (editing) return ''
    const username = form.username.trim()
    if (!/^[A-Za-z0-9._-]{3,64}$/.test(username) || /^\d{11}$/.test(username)) {
      return '用户名须为 3–64 位字母、数字、点、下划线或短横线，不能是 11 位纯数字'
    }
    if (isStudent.value && (!form.studentNo.trim() || [...form.studentNo.trim()].length > 64)) {
      return '学号须为 1–64 个字符'
    }
  } else {
    if (!file.value || !/\.xlsx$/i.test(file.value.name)) return '请选择 .xlsx 格式的学生名单'
    if (!file.value.size || file.value.size > 2 * 1024 * 1024) return '导入文件不能为空，且不能超过 2 MB'
  }
  return passwordError(form.password)
}

async function submit() {
  if (loading.value || saving.value || result.value) return
  error.value = validate()
  if (error.value) return
  const done = await run(async () => {
    // 明确列出接口字段，避免把旧角色的学号、编辑时不可更改的授权或密码一并提交。
    const profile = { realName: form.realName.trim(), mobile: form.mobile.trim() || null }
    if (editing) {
      await users.update(props.person.id, { ...profile, schoolStatus: isStudent.value ? form.schoolStatus : null })
    } else if (importing) {
      result.value = await users.importStudents(form.orgId, form.password, file.value)
      file.value = null
    } else {
      await users.create({
        ...profile, username: form.username.trim(), orgId: form.orgId, roleCode: form.roleCode,
        studentNo: isStudent.value ? form.studentNo.trim() : null, password: form.password,
      })
    }
  })
  if (!done) return
  form.password = ''
  emit('saved')
  // 导入可能只成功一部分：保留服务端返回的原表行号，不能用统一的成功提示覆盖。
  if (!importing) {
    ElMessage.success(`${title}成功`)
    visible.value = false
  }
}
</script>

<template>
  <el-dialog v-model="visible" :title="title" width="min(530px, 92vw)" align-center
    :close-on-click-modal="false" :close-on-press-escape="!saving" :show-close="!saving" @closed="emit('closed')">
    <p v-if="loading" role="status">正在加载可用组织…</p>
    <div v-else-if="loadError">
      <p class="error" role="alert">{{ loadError }}</p>
      <el-button @click="loadOrgs">重新加载</el-button>
    </div>
    <template v-else-if="result">
      <p role="status">批次 #{{ result.batchId }} · 成功 {{ result.successCount }} 人，失败 {{ result.failedCount }} 人</p>
      <template v-if="result.failedCount">
        <p class="notice">请更正下列错误后只导入失败行，已成功的人员无需再次导入。</p>
        <ul class="failures">
          <li v-for="item in result.errors" :key="item.rowNo">
            <strong>第 {{ item.rowNo }} 行</strong>：{{ item.message }}
          </li>
        </ul>
      </template>
      <div class="actions"><el-button type="primary" @click="visible = false">完成</el-button></div>
    </template>
    <form v-else @submit.prevent="submit">
      <p v-if="editing" class="muted">{{ person.username }} · {{ person.orgName }}</p>
      <template v-else>
        <template v-if="!importing">
          <label for="role-code">角色</label>
          <select id="role-code" v-model="form.roleCode" class="field" :disabled="saving" @change="form.orgId = null">
            <option v-for="code in allowedRoles" :key="code" :value="code">{{ roleNames[code] }}</option>
          </select>
        </template>
        <label for="org-id">所属{{ orgNames[orgType] }}</label>
        <select id="org-id" v-model="form.orgId" class="field" :disabled="saving || !choices.length">
          <option :value="null" disabled>请选择{{ orgNames[orgType] }}</option>
          <option v-for="org in choices" :key="org.id" :value="org.id">{{ org.path }}</option>
        </select>
        <p v-if="!choices.length" class="notice">当前范围内暂无可用{{ orgNames[orgType] }}，请先在组织架构中新增。</p>
      </template>
      <template v-if="importing">
        <label for="student-file">学生名单（.xlsx）</label>
        <p class="muted">首个工作表第一行依次为：用户名、姓名、学号、手机号。数据列设为文本，手机号可留空。最多 200 条，不超过 2 MB。</p>
        <input id="student-file" type="file" accept=".xlsx" :disabled="saving" @change="file = $event.target.files[0]" />
      </template>
      <template v-else>
        <template v-if="!editing">
          <label for="new-user">用户名</label>
          <el-input id="new-user" v-model="form.username" :disabled="saving" autocomplete="off" placeholder="3–64 位，不能为 11 位纯数字" />
        </template>
        <label for="real-name">姓名</label>
        <el-input id="real-name" v-model="form.realName" :disabled="saving" />
        <label for="mobile">手机号（选填）</label>
        <el-input id="mobile" v-model="form.mobile" :disabled="saving" inputmode="tel" />
        <template v-if="isStudent && !editing">
          <label for="student-no">学号</label>
          <el-input id="student-no" v-model="form.studentNo" :disabled="saving" placeholder="同一学校内唯一" />
        </template>
        <template v-if="isStudent && editing">
          <label for="school-status">学籍状态 · {{ person.studentNo }}</label>
          <select id="school-status" v-model="form.schoolStatus" class="field" :disabled="saving">
            <option v-for="(name, code) in schoolStatuses" :key="code" :value="code">{{ name }}</option>
          </select>
          <p class="muted">标记离校不会停用账号。</p>
        </template>
      </template>
      <template v-if="!editing">
        <label for="initial-password">{{ importing ? '本批次初始密码' : '初始密码' }}</label>
        <el-input id="initial-password" v-model="form.password" type="password" show-password
          :disabled="saving" autocomplete="new-password" placeholder="8–64 个字符，最多 72 个 UTF-8 字节" />
        <p class="muted">首次登录须修改初始密码。</p>
      </template>
      <p v-if="saving && importing" role="status" class="notice">正在逐行导入，请勿关闭或刷新页面。</p>
      <p v-if="error" role="alert" class="error">{{ error }}</p>
      <div class="actions">
        <el-button :disabled="saving" @click="visible = false">取消</el-button>
        <el-button type="primary" native-type="submit" :loading="saving" :disabled="!editing && !choices.length">
          {{ importing ? '开始导入' : '保存' }}
        </el-button>
      </div>
    </form>
  </el-dialog>
</template>

<style scoped>
input[type="file"] { width: 100%; margin-top: 12px; }
.muted { margin-top: 6px; }
.failures { padding: 0; max-height: 45vh; overflow-y: auto; list-style: none; }
.failures li { padding: 10px 0; border-bottom: 1px solid var(--line); }
</style>
