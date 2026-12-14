import axios from 'axios'

// 使用同源 Session Cookie。仅向页面返回契约字段，不传递含密码的请求配置。
const http = axios.create({ baseURL: '/api', timeout: 12000 })
http.interceptors.response.use(
  ({ data }) => {
    if (data?.code !== 200) throw new Error('服务响应格式异常，请稍后重试')
    return data.data
  },
  ({ response }) => {
    const { status, data } = response || {}
    const message = data?.message || (!status || status >= 500
      ? '无法连接后端服务，请稍后重试'
      : '请求失败，请稍后重试')
    throw Object.assign(new Error(message), { status, data: data?.data })
  },
)

export const getHealth = () => http.get('/system/health')
export const auth = {
  login: (account, password) => http.post('/auth/login', { account, password }),
  me: () => http.get('/auth/me'),
  password: (oldPassword, newPassword) => http.put('/auth/password', { oldPassword, newPassword }),
  grant: (grantId) => http.put('/auth/grant', { grantId }),
  logout: () => http.post('/auth/logout', {}),
}

export const users = {
  page: (page, size) => http.get('/users/page', { params: { page, size } }),
  status: (id, status) => http.put(`/users/${id}/status`, { status }),
  password: (id, newPassword) => http.put(`/users/${id}/password`, { newPassword }),
}
