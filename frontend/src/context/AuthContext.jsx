import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { authApi } from '../api/auth'
import { SESSION_EXPIRED_EVENT, tokenStore } from '../api/client'

const AuthContext = createContext(null)

export function AuthProvider({ children }) {
  const navigate = useNavigate()
  const location = useLocation()
  const [user, setUser] = useState(null)
  const userRef = useRef(null)
  userRef.current = user
  // Nếu đang có token thì phải chờ /auth/me xác nhận trước khi quyết định route guard
  const [loading, setLoading] = useState(() => {
    if (tokenStore.isSessionExpired()) tokenStore.clear() // mở lại trình duyệt sau 24h: xóa token cũ ngay
    return Boolean(tokenStore.getAccess())
  })
  // Mốc hết hạn phiên hiện tại (epoch ms), dùng để hẹn giờ tự đăng xuất
  const [sessionExpiresAt, setSessionExpiresAt] = useState(() => tokenStore.getSessionExpiresAt())

  useEffect(() => {
    if (!tokenStore.getAccess()) return
    let cancelled = false
    authApi
      .me()
      .then((u) => !cancelled && setUser(u))
      .catch(() => {
        if (!cancelled) {
          tokenStore.clear()
          setUser(null)
        }
      })
      .finally(() => !cancelled && setLoading(false))
    return () => {
      cancelled = true
    }
  }, [])

  // Phiên hết hạn (quá 24h hoặc làm mới thất bại): xóa token và chuyển về trang đăng nhập kèm thông báo
  useEffect(() => {
    const onExpired = () => {
      const wasLoggedIn = Boolean(userRef.current)
      tokenStore.clear()
      setSessionExpiresAt(null)
      setUser(null)
      if (wasLoggedIn && !window.location.pathname.startsWith('/login')) {
        navigate('/login', {
          replace: true,
          state: { expired: true, from: window.location.pathname + window.location.search },
        })
      }
    }
    window.addEventListener(SESSION_EXPIRED_EVENT, onExpired)
    return () => window.removeEventListener(SESSION_EXPIRED_EVENT, onExpired)
  }, [navigate])

  // Hẹn giờ tự đăng xuất đúng lúc hết 24h; kiểm tra thêm khi quay lại tab (máy ngủ thì setTimeout có thể trễ)
  useEffect(() => {
    if (!user || !sessionExpiresAt) return undefined
    const expire = () => {
      if (tokenStore.isSessionExpired() || !tokenStore.getAccess()) {
        window.dispatchEvent(new Event(SESSION_EXPIRED_EVENT))
      }
    }
    const delay = Math.min(Math.max(0, sessionExpiresAt - Date.now()) + 500, 2 ** 31 - 1)
    const timer = setTimeout(expire, delay)
    const onVisible = () => document.visibilityState === 'visible' && expire()
    document.addEventListener('visibilitychange', onVisible)
    window.addEventListener('focus', expire)
    return () => {
      clearTimeout(timer)
      document.removeEventListener('visibilitychange', onVisible)
      window.removeEventListener('focus', expire)
    }
  }, [user, sessionExpiresAt])

  // Đổi trang cũng kiểm tra lại (tab mở liên tục qua mốc 24h)
  useEffect(() => {
    if (userRef.current && tokenStore.isSessionExpired()) window.dispatchEvent(new Event(SESSION_EXPIRED_EVENT))
  }, [location.pathname])

  const login = useCallback(async (email, password) => {
    const data = await authApi.login({ email, password })
    tokenStore.set(data.accessToken, data.refreshToken, data.sessionExpiresAt)
    setSessionExpiresAt(data.sessionExpiresAt)
    setUser(data.user)
    return data.user
  }, [])

  const loginWithGoogle = useCallback(async (credential) => {
    const data = await authApi.google(credential)
    tokenStore.set(data.accessToken, data.refreshToken, data.sessionExpiresAt)
    setSessionExpiresAt(data.sessionExpiresAt)
    setUser(data.user)
    return data.user
  }, [])

  const refreshUser = useCallback(async () => {
    const u = await authApi.me()
    setUser(u)
    return u
  }, [])

  const logout = useCallback(async () => {
    await authApi.logout()
    tokenStore.clear()
    setSessionExpiresAt(null)
    setUser(null)
  }, [])

  const value = useMemo(
    () => ({
      user,
      loading,
      isAuthenticated: Boolean(user),
      isAdmin: user?.role === 'ROLE_ADMIN',
      login,
      loginWithGoogle,
      logout,
      refreshUser,
    }),
    [user, loading, login, loginWithGoogle, logout, refreshUser],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

// eslint-disable-next-line react-refresh/only-export-components
export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth phải được dùng bên trong <AuthProvider>')
  return ctx
}
