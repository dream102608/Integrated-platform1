<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { orgs, teachingResources, http, getDashboard } from '../../core/api'
import { activeGrant, canManageDirectory, identity, useAction } from '../../core/session'
import ReviewButtons from '../../core/components/ReviewButtons.vue'

const { run, pending, error } = useAction()
const items = ref([])
const selectedId = ref(null)
const keyword = ref('')
const typeFilter = ref('')
const scopeOrgs = ref([])
const stats = ref(null)
const courses = ref([])
const courseModuleEnabled = ref(false)
const form = ref(null)
const editingId = ref(null)
const uploads = ref([])
const rating = ref(5)
const comment = ref('')
const courseId = ref(null)
const student = computed(() => activeGrant.value?.roleCode === 'STUDENT')
const current = computed(() => items.value.find(row => row.id === selectedId.value))
const owner = computed(() => current.value?.creatorId === identity.value?.id)
const statuses = { DRAFT: '草稿', PENDING: '待审核', REJECTED: '已驳回', PUBLISHED: '已发布', DISABLED: '已停用' }
const availableCourses = computed(() => courses.value.filter(course => ['PUBLISHED', 'OPEN'].includes(course.status)))

async function reload(id = selectedId.value) {
  const params = {}
  if (keyword.value.trim()) params.keyword = keyword.value.trim()
  if (typeFilter.value) params.type = typeFilter.value
  items.value = await teachingResources.list(params)
  selectedId.value = items.value.some(row => row.id === id) ? id : items.value[0]?.id ?? null
  if (!student.value) stats.value = await teachingResources.stats()
  if (current.value?.myRating) rating.value = current.value.myRating
  comment.value = current.value?.myComment || ''
}

async function refresh() {
  await run(async () => {
    if (!student.value) {
      const tree = await orgs.tree()
      scopeOrgs.value = tree.filter(node => node.status === 'ACTIVE')
      const dashboard = await getDashboard()
      courseModuleEnabled.value = dashboard.modules.includes('course')
      if (courseModuleEnabled.value) courses.value = await http.get('/course/courses')
    }
    await reload()
  })
}
onMounted(refresh)

function beginEdit(item = null) {
  editingId.value = item?.id ?? null
  form.value = {
    ownerOrgId: item?.ownerOrgId ?? activeGrant.value.orgId,
    title: item?.title ?? '', resourceType: item?.resourceType ?? '',
    description: item?.description ?? '', tags: item?.tags ?? '',
  }
  uploads.value = []
  error.value = ''
}

function save() {
  run(async () => {
    let id = editingId.value
    if (id) await teachingResources.update(id, form.value)
    else id = (await teachingResources.create(form.value)).id
    if (uploads.value.length) await teachingResources.upload(id, uploads.value)
    form.value = null
    ElMessage.success('资源草稿已保存')
    await reload(id)
  })
}

function act(operation) {
  run(async () => {
    const id = selectedId.value
    await operation(id)
    ElMessage.success('操作成功')
    await reload(id)
  })
}

function preview(file) {
  window.open(`/api/files/${file.id}/preview`, '_blank', 'noopener')
}

function toggleFavorite() {
  if (!current.value) return
  act(id => current.value.favorited ? teachingResources.unfavorite(id) : teachingResources.favorite(id))
}

function saveRating() {
  if (!current.value) return
  act(id => teachingResources.rate(id, rating.value, comment.value))
}

function linkSelectedCourse() {
  if (!current.value || !courseId.value) return
  act(id => teachingResources.linkCourse(id, courseId.value))
}

function unlink(course) {
  act(id => teachingResources.unlinkCourse(id, course))
}
</script>

<template>
  <section class="panel resource-page">
    <div class="heading">
      <div>
        <h1>教学资源</h1>
        <p class="muted">{{ activeGrant.orgName }} · {{ student ? '浏览已发布资源' : '当前授权范围' }}</p>
      </div>
      <div v-if="!form" class="module-buttons">
        <el-button :disabled="pending" @click="refresh">刷新</el-button>
        <el-button v-if="!student" type="primary" :disabled="pending" @click="beginEdit()">新增资源</el-button>
      </div>
    </div>
    <p v-if="error" class="error" role="alert">{{ error }}</p>

    <div v-if="!student && stats" class="resource-stats" aria-label="资源统计">
      <span>资源 {{ stats.total }}</span><span>待审核 {{ stats.pending }}</span><span>已发布 {{ stats.published }}</span>
      <span>预览 {{ stats.previews }}</span><span>下载 {{ stats.downloads }}</span>
      <span>平均评分 {{ Number(stats.averageRating).toFixed(1) }}（{{ stats.ratingCount }}）</span>
    </div>

    <form v-if="form" @submit.prevent="save">
      <h2>{{ editingId ? '编辑资源' : '新增资源' }}</h2>
      <div class="resource-fields">
        <label>归属组织
          <select class="field" v-model.number="form.ownerOrgId" required :disabled="!!editingId">
            <option v-for="org in scopeOrgs" :key="org.id" :value="org.id">{{ org.orgName }}</option>
          </select>
        </label>
        <label>资源名称<input class="field" v-model.trim="form.title" required maxlength="120" /></label>
        <label>资源类型<input class="field" v-model.trim="form.resourceType" required maxlength="40" placeholder="如：教案、课件、视频" /></label>
      </div>
      <label>资源说明<textarea class="field" v-model.trim="form.description" required maxlength="2000" /></label>
      <label>标签（用逗号分隔）<input class="field" v-model.trim="form.tags" maxlength="500" /></label>
      <label>附件（最多 5 个；支持 PNG/JPEG/PDF/DOCX/XLSX，单个不超过 10 MB）
        <input class="field" type="file" multiple accept=".png,.jpg,.jpeg,.pdf,.docx,.xlsx"
          :disabled="pending" @change="uploads = Array.from($event.target.files || [])" />
      </label>
      <div class="module-buttons">
        <el-button :disabled="pending" @click="form = null">取消</el-button>
        <el-button type="primary" :loading="pending" native-type="submit">保存草稿</el-button>
      </div>
    </form>

    <template v-else>
      <div class="resource-filters">
        <el-input v-model="keyword" clearable placeholder="搜索名称或标签" aria-label="搜索资源" />
        <el-input v-model="typeFilter" clearable placeholder="资源类型" aria-label="按资源类型筛选" />
        <el-button :disabled="pending" @click="run(() => reload(null))">查询</el-button>
      </div>
      <div class="resource-grid">
        <aside>
          <p v-if="!items.length" class="empty">{{ pending ? '正在加载…' : '暂无匹配资源' }}</p>
          <button v-for="item in items" :key="item.id" class="resource-tab"
            :class="{ selected: item.id === selectedId }" :disabled="pending" @click="selectedId = item.id">
            <strong>{{ item.title }}</strong><span>{{ statuses[item.status] }} · {{ item.resourceType }}</span>
            <span>★ {{ Number(item.averageRating).toFixed(1) }} · {{ item.favoriteCount }} 收藏</span>
          </button>
        </aside>
        <article v-if="current">
          <div class="heading"><h2>{{ current.title }}</h2><span class="badge">{{ statuses[current.status] }}</span></div>
          <p class="muted">{{ current.ownerOrgName }} · {{ current.resourceType }} · {{ current.createdAt?.replace('T', ' ') }}</p>
          <p class="resource-copy">{{ current.description }}</p>
          <p class="muted">标签：{{ current.tags || '无' }} · {{ current.favoriteCount }} 人收藏 · 平均 {{ Number(current.averageRating).toFixed(1) }} 分（{{ current.ratingCount }} 人评价） · 预览 {{ current.previewCount }} 次 · 下载 {{ current.downloadCount }} 次</p>
          <p v-if="current.reason" class="notice">审核意见：{{ current.reason }}</p>

          <div v-if="!student && owner && ['DRAFT', 'REJECTED'].includes(current.status)" class="module-buttons">
            <el-button :disabled="pending" @click="beginEdit(current)">编辑</el-button>
            <el-button type="primary" :disabled="pending" @click="act(teachingResources.submit)">提交审核</el-button>
          </div>
          <ReviewButtons v-if="current.status === 'PENDING' && !student && canManageDirectory && !owner"
            :pending="pending" @decide="decision => act(id => teachingResources.review(id, decision))" />
          <p v-else-if="current.status === 'PENDING'" class="notice">等待其他有权限的管理员审核。</p>

          <section v-if="current.files.length" class="resource-section">
            <h3>资源附件</h3>
            <ul>
              <li v-for="file in current.files" :key="file.id">
                <span>{{ file.originalName }}（{{ Math.ceil(file.fileSize / 1024) }} KB）</span>
                <el-button text :disabled="pending" @click="preview(file)">预览</el-button>
                <a :href="`/api/files/${file.id}/download`">下载</a>
              </li>
            </ul>
          </section>

          <section v-if="student && current.status === 'PUBLISHED'" class="resource-section">
            <div class="module-buttons">
              <el-button :type="current.favorited ? 'primary' : 'default'" :disabled="pending" @click="toggleFavorite">
                {{ current.favorited ? '已收藏' : '收藏资源' }}
              </el-button>
            </div>
            <h3>我的评价</h3>
            <el-rate v-model="rating" :disabled="pending" aria-label="资源评分" />
            <el-input v-model="comment" type="textarea" maxlength="500" show-word-limit placeholder="可选评价" />
            <el-button class="rating-submit" :disabled="pending" @click="saveRating">提交评价</el-button>
          </section>

          <section v-if="!student && owner && courseModuleEnabled && current.status !== 'DISABLED'" class="resource-section">
            <h3>关联课程</h3>
            <ul v-if="current.courseIds.length">
              <li v-for="id in current.courseIds" :key="id">课程 #{{ id }}
                <el-button text :disabled="pending" @click="unlink(id)">解除关联</el-button>
              </li>
            </ul>
            <div class="module-buttons">
              <el-select v-model="courseId" placeholder="选择已审核课程" clearable>
                <el-option v-for="course in availableCourses" :key="course.id" :value="course.id" :label="course.title" />
              </el-select>
              <el-button :disabled="pending || !courseId" @click="linkSelectedCourse">关联课程</el-button>
            </div>
          </section>
        </article>
        <p v-else-if="!pending" class="empty">选择左侧资源查看详情。</p>
      </div>
    </template>
  </section>
</template>

<style scoped>
.resource-stats, .resource-filters, .resource-fields, .module-buttons { display: flex; flex-wrap: wrap; gap: 10px; align-items: center; }
.resource-stats { margin: 16px 0; }
.resource-stats span { background: #f3f8f7; border-radius: 8px; padding: 8px 12px; }
.resource-filters { margin: 18px 0; }
.resource-filters .el-input { max-width: 230px; }
.resource-fields { display: grid; grid-template-columns: repeat(auto-fit,minmax(min(210px,100%),1fr)); gap: 12px; }
.field { display: block; width: 100%; margin: 6px 0 12px; font-weight: normal; }
textarea.field { min-height: 90px; }
.resource-grid { display: grid; grid-template-columns: minmax(190px,27%) minmax(0,1fr); gap: 24px; margin-top: 18px; }
.resource-grid aside { padding-right: 16px; border-right: 1px solid var(--line); }
.resource-tab { display: grid; width: 100%; text-align: left; color: var(--ink); background: white; border: 0; border-radius: 9px; padding: 12px; margin: 6px 0; cursor: pointer; }
.resource-tab.selected { background: #e5f5f0; box-shadow: inset 3px 0 var(--el-color-primary); }
.resource-tab span, .muted { color: var(--subtle); font-size: 14px; }
.resource-copy { white-space: pre-wrap; }
.resource-section { margin-top: 18px; border-top: 1px solid var(--line); padding-top: 10px; }
.resource-section li { display: flex; gap: 10px; align-items: center; flex-wrap: wrap; padding: 4px 0; }
.rating-submit { margin-top: 10px; }
@media(max-width:760px) { .resource-grid { grid-template-columns: 1fr; } .resource-grid aside { border: 0; padding: 0; max-height: 240px; overflow-y: auto; } }
</style>
