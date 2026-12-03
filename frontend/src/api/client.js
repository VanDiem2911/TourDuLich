import axios from 'axios'

const ACCESS_KEY = 'tdl_access_token'
const REFRESH_KEY = 'tdl_refresh_token'
const SESSION_EXP_KEY = 'tdl_session_expires_at'

/** Đọc payload của JWT (không kiểm chữ ký, chỉ để biết hạn); lỗi thì trả null. */
function jwtPayload(token) {
  try {
    const b64 = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')
    return JSON.parse(atob(b64.padEnd(b64.length + ((4 - (b64.length % 4)) % 4), '=')))
  } catch {
    return null
  }
}

/**
 * Phiên đăng nhập sống tối đa 24h kể từ lúc đăng nhập (backend quyết định, trả về sessionExpiresAt).
 * Hết hạn thì xóa token khỏi trình duyệt và bắt đăng nhập lại.
 */
export const tokenStore = {
  getAccess: () => localStorage.getItem(ACCESS_KEY),
  getRefresh: () => localStorage.getItem(REFRESH_KEY),
  set(access, refresh, sessionExpiresAt) {
    localStorage.setItem(ACCESS_KEY, access)
    if (refresh) localStorage.setItem(REFRESH_KEY, refresh)
    if (sessionExpiresAt) localStorage.setItem(SESSION_EXP_KEY, String(sessionExpiresAt))
  },
  /** Mốc hết hạn phiên (epoch ms); phiên cũ chưa lưu mốc thì lấy từ refresh token. */
  getSessionExpiresAt() {
    const saved = Number(localStorage.getItem(SESSION_EXP_KEY))
    if (saved) return saved
    const refresh = localStorage.getItem(REFRESH_KEY)
    const p = refresh && jwtPayload(refresh)
    if (p?.sexp) return Number(p.sexp)
    return p?.exp ? p.exp * 1000 : null
  },
  isSessionExpired() {
    if (!localStorage.getItem(ACCESS_KEY)) return false
    const exp = tokenStore.getSessionExpiresAt()
    return exp != null && Date.now() >= exp
  },
  clear() {
    localStorage.removeItem(ACCESS_KEY)
    localStorage.removeItem(REFRESH_KEY)
    localStorage.removeItem(SESSION_EXP_KEY)
  },
}

/** Phát khi phiên đăng nhập hết hạn hẳn (refresh thất bại) để AuthContext dọn state. */
export const SESSION_EXPIRED_EVENT = 'auth:session-expired'

/**
 * Địa chỉ gốc của backend, đọc từ biến môi trường VITE_API_URL lúc build (vd. https://xxxx.trycloudflare.com).
 * Để trống = gọi cùng origin qua '/api': Vite proxy khi dev, nginx khi chạy Docker, rewrites của vercel.json trên Vercel.
 * Có giá trị = FE gọi thẳng sang backend (khác origin) nên backend phải cho phép origin của FE trong CORS_ALLOWED_ORIGINS.
 */
export const API_BASE = (import.meta.env.VITE_API_URL || '').trim().replace(/\/+$/, '').replace(/\/api$/, '')

/** Ảnh admin tải lên có dạng /uploads/xxx.jpg do backend phục vụ; khi FE và BE khác origin phải nối thêm địa chỉ backend. */
export function assetUrl(url) {
  return API_BASE && typeof url === 'string' && url.startsWith('/uploads/') ? API_BASE + url : url
}

const api = axios.create({
  baseURL: `${API_BASE}/api`,
  withCredentials: true, // giữ nguyên cấu hình cũ; xác thực bằng header Bearer, giỏ tour lưu CSDL theo tài khoản
  timeout: 15000,
})

api.interceptors.request.use((config) => {
  // Quá 24h kể từ khi đăng nhập: xóa token, không gửi kèm nữa và báo AuthContext chuyển về trang đăng nhập
  if (tokenStore.isSessionExpired()) {
    tokenStore.clear()
    window.dispatchEvent(new Event(SESSION_EXPIRED_EVENT))
  }
  const token = tokenStore.getAccess()
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

// Chỉ một request refresh chạy tại một thời điểm; các request 401 khác chờ chung kết quả.
let refreshing = null

async function refreshAccessToken() {
  const refreshToken = tokenStore.getRefresh()
  if (!refreshToken) throw new Error('no refresh token')
  // Dùng axios gốc để không đi qua interceptor này (tránh vòng lặp vô hạn)
  const { data } = await axios.post(`${API_BASE}/api/auth/refresh`,{ refreshToken }, { withCredentials: true })
  tokenStore.set(data.accessToken, data.refreshToken, data.sessionExpiresAt)
  return data.accessToken
}

api.interceptors.response.use(
  (res) => res,
  async (error) => {
    const original = error.config
    const status = error.response?.status
    const isAuthCall = original?.url?.startsWith('/auth/')

    if (status === 401 && original && !original._retried && !isAuthCall && tokenStore.getRefresh()) {
      original._retried = true
      try {
        refreshing ??= refreshAccessToken().finally(() => {
          refreshing = null
        })
        const newToken = await refreshing
        original.headers.Authorization = `Bearer ${newToken}`
        return api(original)
      } catch {
        tokenStore.clear()
        window.dispatchEvent(new Event(SESSION_EXPIRED_EVENT))
      }
    }
    return Promise.reject(error)
  },
)

/** Lấy thông điệp lỗi thân thiện từ response của backend (ErrorResponse). */
export function getErrorMessage(error, fallback = 'Có lỗi xảy ra, vui lòng thử lại sau!') {
  if (error?.response) return error.response.data?.message || fallback
  if (error?.code === 'ECONNABORTED' || error?.request) {
    return 'Không thể kết nối đến máy chủ, vui lòng kiểm tra mạng và thử lại.'
  }
  return fallback
}

/** Lỗi theo từng trường ({ email: '...' }) nếu backend trả về. */
export function getFieldErrors(error) {
  return error?.response?.data?.fieldErrors || {}
}

export default api
