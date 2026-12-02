import api from './client'

export const authApi = {
  register: (payload) => api.post('/auth/register', payload).then((r) => r.data),
  login: (payload) => api.post('/auth/login', payload).then((r) => r.data),
  google: (credential) => api.post('/auth/google', { credential }).then((r) => r.data),
  forgotPassword: (email) => api.post('/auth/forgot-password', { email }).then((r) => r.data),
  verifyResetCode: (payload) => api.post('/auth/verify-reset-code', payload).then((r) => r.data),
  resetPassword: (payload) => api.post('/auth/reset-password', payload).then((r) => r.data),
  googleConfig: () => api.get('/auth/google/config').then((r) => r.data),
  logout: () => api.post('/auth/logout').catch(() => undefined), // lỗi mạng khi logout không được chặn đăng xuất
  me: () => api.get('/auth/me').then((r) => r.data),
}
