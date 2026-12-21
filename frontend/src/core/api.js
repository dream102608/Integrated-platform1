import axios from 'axios'

// 使用同源 Session Cookie。仅向页面返回契约字段，不传递含密码的请求配置。
export const http = axios.create({ baseURL: '/api', timeout: 12000 })
http.interceptors.response.use(
  ({ data }) => {
    // 附件下载直接返回文件流，没有业务响应外壳。
    if (data instanceof Blob) return data
    if (data?.code !== 200) throw new Error('服务响应格式异常，请稍后重试')
    return data.data
  },
  async ({ response }) => {
    const status = response?.status
    let data = response?.data
    // 指定了 responseType: 'blob' 后，权限错误的 JSON 也会被包装成 Blob。
    if (data instanceof Blob) {
      try { data = JSON.parse(await data.text()) } catch { data = null }
    }
    const message = data?.message || (!status || status >= 500
      ? '无法连接后端服务，请稍后重试'
      : '请求失败，请稍后重试')
    throw Object.assign(new Error(message), { status, data: data?.data })
  },
)

export const getHealth = () => http.get('/system/health')
export const getDashboard = () => http.get('/dashboard')
export const auditLogs = params => http.get('/audit-logs', { params })
export const notifications = {
  inbox: () => http.get('/notifications'),
  read: id => http.post(`/notifications/${id}/read`),
  readAll: () => http.post('/notifications/read-all'),
}

export const archive = {
  me: () => http.get('/archive/me'),
  students: params => http.get('/archive/students', { params }),
  student: id => http.get(`/archive/students/${id}`),
  export: params => http.get('/archive/export', { params, responseType: 'blob', timeout: 60000 }),
}

export const stats = {
  overview: orgId => http.get('/stats/overview', { params: { orgId } }),
  export: orgId => http.get('/stats/export', { params: { orgId }, responseType: 'blob', timeout: 60000 }),
}

export const certificates = {
  list: params => http.get('/certificates', { params }),
  detail: certificateNo => http.get(`/certificates/${encodeURIComponent(certificateNo)}`),
}

export const practiceImports = {
  upload: (scopeOrgId, file, type = 'EXTERNAL', overwrite = false) => {
    const form = new FormData()
    form.append('scopeOrgId', scopeOrgId)
    form.append('type', type)
    form.append('overwrite', String(overwrite))
    form.append('file', file)
    return http.post('/practice/import-batches', form, { timeout: 180000 })
  },
  batches: () => http.get('/practice/import-batches'),
  batch: id => http.get(`/practice/import-batches/${id}`),
  revokeBatch: id => http.post(`/practice/import-batches/${id}/revoke`),
  externalHours: () => http.get('/practice/external-hours'),
  hours: params => http.get('/practice/hour-records', { params }),
  createHour: input => http.post('/practice/hour-records', input),
  reviewHour: (id, decision) => http.post(`/practice/hour-records/${id}/review`, decision),
}

export const practice = {
  leaders: () => http.get('/practice/leaders'),
  checkinByCode: code => http.post('/practice/checkin-by-code', { code }),
  checkinCode: id => http.post(`/practice/projects/${id}/checkin-code`),
  uploadProjectFiles: (id, files) => {
    const form = new FormData()
    for (const file of files) form.append('attachments', file)
    return http.post(`/practice/projects/${id}/attachments`, form, { timeout: 120000 })
  },
  addRecord: (id, data) => {
    const form = new FormData()
    form.append('title', data.title)
    form.append('content', data.content)
    if (data.recordedAt) form.append('recordedAt', data.recordedAt)
    for (const file of data.attachments || []) form.append('attachments', file)
    return http.post(`/practice/projects/${id}/records`, form, { timeout: 120000 })
  },
  addOutcome: (id, data) => {
    const form = new FormData()
    form.append('title', data.title)
    form.append('category', data.category)
    form.append('summary', data.summary)
    for (const file of data.attachments || []) form.append('attachments', file)
    return http.post(`/practice/projects/${id}/outcomes`, form, { timeout: 120000 })
  },
  reviewOutcome: (id, outcomeId, decision) =>
    http.post(`/practice/projects/${id}/outcomes/${outcomeId}/review`, decision),
  archiveOutcome: (id, outcomeId) => http.post(`/practice/projects/${id}/outcomes/${outcomeId}/archive`),
  showcase: params => http.get('/practice/outcomes', { params }),
  showcaseColleges: () => http.get('/practice/outcomes/colleges'),
}

export const courseQuestionBank = {
  list: courseId => http.get('/course/question-bank', { params: { courseId } }),
  manage: params => http.get('/course/question-bank/manage', { params }),
  create: question => http.post('/course/question-bank', question),
  update: (id, question) => http.put(`/course/question-bank/${id}`, question),
  disable: id => http.put(`/course/question-bank/${id}/disable`),
  enable: id => http.put(`/course/question-bank/${id}/enable`),
  import: (ownerOrgId, file, courseId = null) => {
    const form = new FormData()
    if (ownerOrgId != null) form.append('ownerOrgId', ownerOrgId)
    if (courseId != null) form.append('courseId', courseId)
    form.append('file', file)
    return http.post('/course/question-bank/import', form, { timeout: 120000 })
  },
}

export const teachingResources = {
  list: params => http.get('/resources', { params }),
  stats: () => http.get('/resources/stats'),
  create: input => http.post('/resources', input),
  update: (id, input) => http.put(`/resources/${id}`, input),
  upload: (id, files) => {
    const form = new FormData()
    for (const file of files) form.append('uploads', file)
    return http.post(`/resources/${id}/files`, form, { timeout: 120000 })
  },
  submit: id => http.post(`/resources/${id}/submit-review`),
  review: (id, decision) => http.post(`/resources/${id}/review`, decision),
  favorite: id => http.put(`/resources/${id}/favorites`),
  unfavorite: id => http.delete(`/resources/${id}/favorites`),
  rate: (id, rating, comment) => http.post(`/resources/${id}/reviews`, { rating, comment }),
  linkCourse: (id, courseId) => http.post(`/resources/${id}/courses/${courseId}`),
  unlinkCourse: (id, courseId) => http.delete(`/resources/${id}/courses/${courseId}`),
}

export const orgs = {
  tree: () => http.get('/orgs/tree'),
  create: (org) => http.post('/orgs', org),
  update: (id, org) => http.put(`/orgs/${id}`, org),
}

export const auth = {
  session: () => http.get('/auth/session'),
  login: (account, password) => http.post('/auth/login', { account, password }),
  register: ({ inviteCode, studentNo, realName, password }) =>
    http.post('/auth/register', { inviteCode, studentNo, realName, password }),
  smsCode: (mobile) => http.post('/auth/sms-code', { mobile }),
  smsLogin: (mobile, code) => http.post('/auth/sms-login', { mobile, code }),
  me: () => http.get('/auth/me'),
  password: (oldPassword, newPassword) => http.put('/auth/password', { oldPassword, newPassword }),
  grant: (grantId) => http.put('/auth/grant', { grantId }),
  logout: () => http.post('/auth/logout', {}),
}

export const users = {
  invite: ({ orgId, studentNo, realName, mobile }) =>
    http.post('/users/invitations', { orgId, studentNo, realName, mobile }),
  directory: (page, size, keyword = '') => http.get('/users/directory', { params: { page, size, keyword } }),
  create: (user) => http.post('/users', user),
  update: (id, changes) => http.put(`/users/${id}`, changes),
  importStudents: (orgId, password, file) => {
    const form = new FormData()
    form.append('orgId', orgId)
    form.append('password', password)
    form.append('file', file)
    // 批量开户要逐个计算密码哈希，不能沿用普通查询的 12 秒超时，也不能自动重试写入。
    return http.post('/users/import', form, { timeout: 180000 })
  },
  // A1 的安全操作单独保留，不能借用上面的人员维护权限。
  page: (page, size) => http.get('/users/page', { params: { page, size } }),
  status: (id, status) => http.put(`/users/${id}/status`, { status }),
  password: (id, newPassword) => http.put(`/users/${id}/password`, { newPassword }),
}
