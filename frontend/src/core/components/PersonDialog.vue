<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElDialog, ElMessage } from 'element-plus'
import { orgs, users } from '../api'
import { allowedRoles, passwordError, useAction } from '../session'
import { buildOrgTree, orgNames, orgRows, roleNames, roleOrgTypes, schoolStatuses } from '../management'

// 邀请、导入只选当前授权下的班级。邀请时由学生自设用户名和密码，管理员只核对资料。
// 父级在关闭时销毁本组件，所以每次打开只处理一个目标、一次提交。
const props = defineProps({
  mode: { type: String, required: true },
  person: Object,
})
const emit = defineEmits(['closed', 'saved'])
const creating = props.mode === 'create'
const editing = props.mode === 'edit'
const importing = props.mode === 'import'
const inviting = props.mode === 'invite'
const title = { create: '新增人员', edit: '编辑人员', import: '导入学生', invite: '邀请注册' }[props.mode]
const visible = ref(true)
const file = ref(null)
const result = ref(null)
const form = reactive({
  username: '', realName: props.person?.realName || '', mobile: props.person?.mobile || '',
  roleCode: 'STUDENT', orgId: null, studentNo: '', schoolStatus: props.person?.schoolStatus,
  major: props.person?.major || '', grade: props.person?.grade || '',
  enrollmentYear: props.person?.enrollmentYear ?? '', password: '',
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
    if (isStudent.value && (!form.studentNo.trim() || [...form.studentNo.trim()].length > 64)) {
      return '学号须为 1–64 个字符'
    }
    if (inviting) return ''
    const username = form.username.trim()
    if (!/^[A-Za-z0-9._-]{3,64}$/.test(username) || /^\d{11}$/.test(username)) {
      return '用户名须为 3–64 位字母、数字、点、下划线或短横线，不能是 11 位纯数字'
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
      const year = form.enrollmentYear === '' || form.enrollmentYear == null ? null : Number(form.enrollmentYear)
      if (year != null && (!Number.isInteger(year) || year < 1900 || year > 2100)) return '入学年份应为 1900–2100 的整数'
      await users.update(props.person.id, {
        ...profile, schoolStatus: isStudent.value ? form.schoolStatus : null,
        major: isStudent.value ? (form.major.trim() || null) : null,
        grade: isStudent.value ? (form.grade.trim() || null) : null,
        enrollmentYear: isStudent.value ? year : null,
      })
    } else if (inviting) {
      result.value = await users.invite({ ...profile, orgId: form.orgId, studentNo: form.studentNo.trim() })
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
  // 发码不等于开户，不刷新人员列表；邀请码仅保留在当前弹窗，关闭后不可回看。
  if (!done || inviting) return
  form.password = ''
  emit('saved')
  // 导入可能只成功一部分：保留服务端返回的原表行号，不能用统一的成功提示覆盖。
  if (!importing) {
    ElMessage.success(`${title}成功`)
    visible.value = false
  }
}

async function copyInvite() {
  try {
    await navigator.clipboard.writeText(result.value.inviteCode)
    ElMessage.success('邀请码已复制')
  } catch {
    ElMessage.warning('无法自动复制，请选中邀请码手动复制')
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
    <template v-else-if="inviting && result">
      <p role="status">已为 {{ form.realName }}（{{ form.studentNo }}）生成邀请码</p>
      <code id="generated-invite-code">{{ result.inviteCode }}</code>
      <p class="muted">有效期至 <time :datetime="result.expiresAt">{{ result.expiresAt.replace('T', ' ').slice(0, 19) }}</time></p>
      <p class="notice">邀请码仅展示一次，关闭后无法查看。请私下交给学生本人，在登录页选择“学生注册”。</p>
      <div class="actions">
        <el-button @click="visible = false">完成</el-button>
        <el-button type="primary" @click="copyInvite">复制邀请码</el-button>
      </div>
    </template>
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
        <p v-if="inviting" class="notice">请核对学生资料。邀请码 24 小时内有效，同校同学号再次生成将替换原码。</p>
        <template v-if="creating">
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
        <template v-if="creating">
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
          <label for="major">专业（选填）</label>
          <el-input id="major" v-model="form.major" :disabled="saving" maxlength="100" />
          <label for="grade">年级（选填）</label>
          <el-input id="grade" v-model="form.grade" :disabled="saving" maxlength="20" placeholder="如 2024级" />
          <label for="enrollment-year">入学年份（选填）</label>
          <el-input id="enrollment-year" v-model="form.enrollmentYear" :disabled="saving" inputmode="numeric" placeholder="如 2024" />
        </template>
      </template>
      <template v-if="creating || importing">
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
          {{ inviting ? '生成邀请码' : importing ? '开始导入' : '保存' }}
        </el-button>
      </div>
    </form>
  </el-dialog>
</template>

<style scoped>
input[type="file"] { width: 100%; margin-top: 12px; }
#generated-invite-code {
  display: block;
  margin: 14px 0;
  padding: 12px;
  border-radius: 8px;
  color: var(--el-color-primary-dark-2);
  background: var(--el-color-primary-light-9);
  font-size: 17px;
  text-align: center;
  overflow-wrap: anywhere;
  user-select: all;
}
.muted { margin-top: 6px; }
.failures { padding: 0; max-height: 45vh; overflow-y: auto; list-style: none; }
.failures li { padding: 10px 0; border-bottom: 1px solid var(--line); }
</style>
