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
