import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { authApi } from '../api/auth'
import { getErrorMessage } from '../api/client'
import { useAuth } from '../context/AuthContext'
import { flush, track } from '../tracking/tracker'

const GIS_SRC = 'https://accounts.google.com/gsi/client'
let gisPromise = null

/** Nạp thư viện Google Identity Services một lần duy nhất cho cả app. */
function loadGis() {
  if (window.google?.accounts?.id) return Promise.resolve()
  if (!gisPromise) {
    gisPromise = new Promise((resolve, reject) => {
      const s = document.createElement('script')
      s.src = GIS_SRC
      s.async = true
      s.defer = true
      s.onload = () => resolve()
      s.onerror = () => {
        gisPromise = null
        reject(new Error('Không tải được Google Sign-In'))
      }
      document.head.appendChild(s)
    })
  }
  return gisPromise
}

/**
 * Nút "Đăng nhập bằng Google". Client ID lấy từ backend (GOOGLE_CLIENT_ID); backend chưa cấu hình thì nút tự ẩn.
 * Google trả về ID token, backend kiểm tra rồi cấp JWT như đăng nhập thường (email chưa có tài khoản thì tự tạo).
 *
 * @param {string} [redirectTo] trang chuyển tới sau khi đăng nhập (mặc định: Admin → /admin, khách → /)
 * @param {(msg: string) => void} onError hiển thị lỗi ở form cha
 * @param {'signin_with'|'signup_with'|'continue_with'} [text]
 */
export default function GoogleLoginButton({ redirectTo, onError, text = 'signin_with' }) {
  const { loginWithGoogle } = useAuth()
  const navigate = useNavigate()
  const holderRef = useRef(null)
  const [clientId, setClientId] = useState(null)
  const [busy, setBusy] = useState(false)

  // Giữ callback mới nhất cho Google gọi mà không phải khởi tạo lại nút
  const handlerRef = useRef(null)
  handlerRef.current = async ({ credential }) => {
    setBusy(true)
    onError?.('')
    try {
      const user = await loginWithGoogle(credential)
      track('login', { method: 'google' })
      flush()
      navigate(redirectTo || (user.role === 'ROLE_ADMIN' ? '/admin' : '/'), { replace: true })
    } catch (err) {
      onError?.(getErrorMessage(err, 'Đăng nhập bằng Google thất bại, vui lòng thử lại!'))
      setBusy(false)
    }
  }

  useEffect(() => {
    let cancelled = false
    authApi
      .googleConfig()
      .then((cfg) => !cancelled && cfg?.enabled && cfg.clientId && setClientId(cfg.clientId))
      .catch(() => undefined) // backend cũ/không có endpoint: chỉ ẩn nút
    return () => {
      cancelled = true
    }
  }, [])

  useEffect(() => {
    if (!clientId) return
    let cancelled = false
    loadGis()
      .then(() => {
        if (cancelled || !holderRef.current) return
        window.google.accounts.id.initialize({
          client_id: clientId,
          callback: (resp) => handlerRef.current(resp),
          ux_mode: 'popup',
          use_fedcm_for_prompt: true,
        })
        const width = Math.min(400, Math.max(200, holderRef.current.offsetWidth || 360))
        window.google.accounts.id.renderButton(holderRef.current, {
          type: 'standard',
          theme: 'outline',
          size: 'large',
          shape: 'pill',
          text,
          logo_alignment: 'center',
          locale: 'vi',
          width,
        })
      })
      .catch(() => !cancelled && onError?.('Không tải được nút đăng nhập Google, vui lòng kiểm tra kết nối mạng.'))
    return () => {
      cancelled = true
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [clientId, text])

  if (!clientId) return null

  return (
    <div className="oauth">
      <div className="oauth__divider" role="separator">
        <span>hoặc</span>
      </div>
      <div className="oauth__google" ref={holderRef} aria-busy={busy} />
      {busy && (
        <p className="field-hint oauth__busy" role="status">
          <span className="spinner" aria-hidden="true" /> Đang đăng nhập bằng Google...
        </p>
      )}
    </div>
  )
}
