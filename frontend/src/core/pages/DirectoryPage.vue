<script setup>
import { onMounted, ref } from 'vue'
import { ElDialog, ElPagination } from 'element-plus'
import 'element-plus/es/components/dialog/style/css'
import 'element-plus/es/components/pagination/style/css'
import { Key, Plus, Search, Upload } from '@element-plus/icons-vue'
import PersonDialog from '../components/PersonDialog.vue'
import UserFiles from '../components/UserFiles.vue'
import { users } from '../api'
import { accountStatuses, roleNames, schoolStatuses } from '../management'
import { activeGrant, canManageDirectory, useAction } from '../session'

const page = ref(1)
const size = 10
const total = ref(0)
const records = ref([])
const input = ref('')
const keyword = ref('')
const { pending, error, run } = useAction()

// 将正在输入的文字与当前查询条件分开，翻页和编辑后刷新沿用上次提交的条件。
function load(nextPage = page.value, term = keyword.value) {
  return run(async () => {
    let result = await users.directory(nextPage, size, term)
    // 编辑姓名后可能不再命中筛选，若最后一页因此消失，回到新的末页。
    const lastPage = Math.max(1, Math.ceil(result.total / size))
    if (nextPage > lastPage) {
      nextPage = lastPage
      result = await users.directory(nextPage, size, term)
    }
    page.value = nextPage
    keyword.value = term
    records.value = result.records
    total.value = result.total
  })
}
onMounted(() => load())

const dialog = ref(null)
const filesVisible = ref(false)
const fileOwner = ref(null)

function openFiles(person) {
  // 附件权限按范围校验，不等同于可编辑资料。只传目标用户的数字 ID。
  fileOwner.value = person
  filesVisible.value = true
}
</script>

<template>
  <section class="panel">
    <div class="heading">
      <div>
        <h1>{{ canManageDirectory ? '人员管理' : activeGrant.roleCode === 'TEACHER' ? '班级名录' : '本人资料' }}</h1>
        <p class="muted">{{ activeGrant.orgName }} · {{ activeGrant.roleName }}</p>
      </div>
      <div v-if="canManageDirectory" class="tools">
        <el-button :icon="Key" :disabled="pending" @click="dialog = { mode: 'invite' }">邀请注册</el-button>
        <el-button :icon="Upload" :disabled="pending" @click="dialog = { mode: 'import' }">导入学生</el-button>
        <el-button type="primary" :icon="Plus" :disabled="pending"
          @click="dialog = { mode: 'create' }">新增人员</el-button>
      </div>
    </div>
    <form class="search" role="search" @submit.prevent="load(1, input.trim())">
      <el-input v-model="input" placeholder="用户名、姓名或学号" aria-label="搜索人员" clearable
        :disabled="pending" :prefix-icon="Search" @clear="load(1, '')" />
      <el-button type="primary" plain native-type="submit" :loading="pending">查询</el-button>
    </form>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-else-if="pending && !records.length" class="empty" role="status">正在加载人员…</p>
    <p v-else-if="!records.length" class="empty">{{ keyword ? '未找到匹配的人员' : '暂无人员' }}</p>
    <div v-if="records.length" class="table-wrap">
      <table>
        <thead>
          <tr>
            <th>姓名 / 用户名</th><th>角色</th><th>所属组织</th>
            <th v-if="canManageDirectory">手机号</th>
            <th>学号 / 学籍</th><th>账号状态</th><th v-if="canManageDirectory">操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="person in records" :key="person.id">
            <td data-label="姓名 / 用户名">
              <div><strong>{{ person.realName }}</strong><p class="muted">{{ person.username }}</p></div>
            </td>
            <td data-label="角色">{{ person.roleCodes.map(code => roleNames[code] || code).join('、') || '未授权' }}</td>
            <td data-label="所属组织">{{ person.orgName }}</td>
            <td v-if="canManageDirectory" data-label="手机号">{{ person.mobile || '—' }}</td>
            <td data-label="学号 / 学籍">
              <div v-if="person.studentNo">
                {{ person.studentNo }}<p class="muted">{{ schoolStatuses[person.schoolStatus] }}</p>
              </div>
              <span v-else>—</span>
            </td>
            <td data-label="账号状态">
              <span class="badge" :class="person.userStatus === 'ACTIVE' ? 'success' : 'danger'">
                {{ accountStatuses[person.userStatus] || person.userStatus }}
              </span>
            </td>
            <td v-if="canManageDirectory" data-label="操作">
              <div class="tools">
                <el-button v-if="person.editable" type="primary" link :disabled="pending"
                  @click="dialog = { mode: 'edit', person }">编辑</el-button>
                <el-button type="primary" link :disabled="pending" @click="openFiles(person)">附件</el-button>
              </div>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <div v-if="!error && total" class="pager">
      <span class="muted">共 {{ total }} 人</span>
      <el-pagination :current-page="page" :page-size="size" :total="total" :pager-count="5"
        layout="prev, pager, next" :disabled="pending" @current-change="load" />
    </div>
  </section>

  <!-- 关闭时销毁表单，避免再次打开时显示上次的邀请码、初始密码、文件或人员信息。 -->
  <PersonDialog v-if="dialog && canManageDirectory" v-bind="dialog" @saved="load()" @closed="dialog = null" />
  <el-dialog v-if="canManageDirectory" v-model="filesVisible" title="人员附件" width="min(720px, 92vw)"
    destroy-on-close align-center @closed="fileOwner = null">
    <template v-if="fileOwner">
      <p class="owner">{{ fileOwner.realName }}（{{ fileOwner.username }}） · {{ fileOwner.orgName }}</p>
      <UserFiles :key="fileOwner.id" :user-id="fileOwner.id" />
    </template>
  </el-dialog>
</template>

<style scoped>
.tools, .search { display: flex; align-items: center; gap: 10px; }
.tools { flex-wrap: wrap; }
.tools .el-button { margin: 0; }
.search { max-width: 440px; margin-top: 22px; }
.owner { font-weight: 600; margin-bottom: 16px; }
td p { font-size: 13px; }
@media (max-width: 480px) {
  .heading .tools { width: 100%; gap: 6px; }
  .heading .tools .el-button { flex: 1; padding-inline: 6px; }
}
</style>
