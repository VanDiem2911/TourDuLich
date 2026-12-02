import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { authApi } from '../../api/auth'
import { getErrorMessage, getFieldErrors } from '../../api/client'
import { useAuth } from '../../context/AuthContext'

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const RESEND_SECONDS = 60 // khớp với thời gian chờ của backend (PasswordResetCodes.COOLDOWN)

function validateReset(f) {
  const e = {}
  if (!f.newPassword) e.newPassword = 'Vui lòng nhập mật khẩu mới'
  else if (f.newPassword.length < 6 || f.newPassword.length > 72) e.newPassword = 'Mật khẩu phải từ 6 đến 72 ký tự'
  if (f.confirmPassword !== f.newPassword) e.confirmPassword = 'Xác nhận mật khẩu không khớp'
  return e
}

const STEPS = { email: 1, code: 2, password: 3 }
const SUBMIT_LABEL = { email: 'Gửi mã xác nhận', code: 'Xác nhận mã', password: 'Đổi mật khẩu' }

/** Quên mật khẩu: 1) nhập email để nhận mã 6 số, 2) xác nhận mã, 3) mã đúng mới được đặt mật khẩu mới. */
export default function ForgotPassword() {
  const navigate = useNavigate()
  const { isAuthenticated, logout } = useAuth()
  const [step, setStep] = useState('email')
  const [form, setForm] = useState({ email: '', code: '', newPassword: '', confirmPassword: '' })
  const [resetToken, setResetToken] = useState('') // vé backend cấp sau khi xác nhận đúng mã
  const [errors, setErrors] = useState({})
  const [formError, setFormError] = useState('')
  const [message, setMessage] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [wait, setWait] = useState(0)

  useEffect(() => {
    if (wait <= 0) return undefined
    const t = setTimeout(() => setWait((w) => w - 1), 1000)
    return () => clearTimeout(t)
  }, [wait])

  const onChange = (e) => {
    const { name } = e.target
    const value = name === 'code' ? e.target.value.replace(/\D/g, '').slice(0, 6) : e.target.value
    setForm((f) => ({ ...f, [name]: value }))
    setErrors((er) => ({ ...er, [name]: undefined }))
  }

  const sendCode = async () => {
    setFormError('')
    setMessage('')
    const email = form.email.trim()
    if (!EMAIL_RE.test(email)) {
      setErrors({ email: email ? 'Email không đúng định dạng' : 'Vui lòng nhập email' })
      return
    }
    setSubmitting(true)
    try {
      const data = await authApi.forgotPassword(email)
      setMessage(data.message)
      setForm((f) => ({ ...f, code: '' }))
      setErrors({})
      setWait(RESEND_SECONDS)
      setStep('code')
    } catch (err) {
      setErrors(getFieldErrors(err))
      setFormError(getErrorMessage(err))
    } finally {
      setSubmitting(false)
    }
  }

  const verifyCode = async () => {
    setFormError('')
    if (!/^\d{6}$/.test(form.code)) {
      setErrors({ code: 'Mã xác nhận gồm 6 chữ số' })
      return
    }
    setSubmitting(true)
    try {
      const data = await authApi.verifyResetCode({ email: form.email.trim(), code: form.code })
      setResetToken(data.resetToken)
      setErrors({})
      setMessage('Xác nhận mã thành công! Vui lòng đặt mật khẩu mới.')
      setStep('password')
    } catch (err) {
      setMessage('')
      setErrors(getFieldErrors(err))
      setFormError(getErrorMessage(err))
    } finally {
      setSubmitting(false)
    }
  }

  /** Về bước 1 để xin mã mới (vd. để quá 10 phút mới đặt mật khẩu). */
  const restart = () => {
    setStep('email')
    setResetToken('')
    setForm((f) => ({ ...f, code: '', newPassword: '', confirmPassword: '' }))
    setErrors({})
    setFormError('')
    setMessage('')
  }

  const resetPassword = async () => {
    setFormError('')
    const found = validateReset(form)
    setErrors(found)
    if (Object.keys(found).length) return
    setSubmitting(true)
    try {
      await authApi.resetPassword({
        email: form.email.trim(),
        resetToken,
        newPassword: form.newPassword,
        confirmPassword: form.confirmPassword,
      })
      if (isAuthenticated) await logout() // trình duyệt đang đăng nhập sẵn: đăng xuất để vào lại bằng mật khẩu mới
      navigate('/login', { replace: true, state: { passwordReset: true } })
    } catch (err) {
      setMessage('')
      setErrors(getFieldErrors(err))
      setFormError(getErrorMessage(err, 'Đặt lại mật khẩu thất bại, vui lòng thử lại sau!'))
      setSubmitting(false)
    }
  }

  const onSubmit = (e) => {
    e.preventDefault()
    if (step === 'email') sendCode()
    else if (step === 'code') verifyCode()
    else resetPassword()
  }

  const field = (name, label, props) => (
    <div className="form-field">
      <label htmlFor={name}>{label}</label>
      <input
        id={name}
        name={name}
        className="input"
        value={form[name]}
        onChange={onChange}
        aria-invalid={Boolean(errors[name])}
        aria-describedby={errors[name] ? `${name}-error` : undefined}
        required
        {...props}
      />
      {errors[name] && (
        <span id={`${name}-error`} className="field-error" role="alert">
          {errors[name]}
        </span>
      )}
    </div>
  )

  return (
    <div className="split">
      <div className="split__art" style={{ backgroundImage: 'url(/img/hero/hero-2.jpg)' }} aria-hidden="true">
        <div>
          <blockquote>Chuyến đi hay nhất là chuyến bạn đã kịp đặt chỗ.</blockquote>
          <cite>TourDuLich · Lữ hành</cite>
        </div>
      </div>
      <div className="split__form">
        <div className="auth-card">
          <h1>Quên mật khẩu</h1>
          <p className="field-hint">
            Bước {STEPS[step]}/3:{' '}
            {step === 'email' && 'Nhập email đã đăng ký, chúng tôi sẽ gửi mã xác nhận 6 số.'}
            {step === 'code' && `Nhập mã đã gửi tới ${form.email.trim()} (có hiệu lực 10 phút).`}
            {step === 'password' && `Đặt mật khẩu mới cho ${form.email.trim()}.`}
          </p>
          <form className="form" onSubmit={onSubmit} noValidate>
            {formError && (
              <div className="alert alert-error" role="alert">
                {formError}
              </div>
            )}
            {message && (
              <div className="alert alert-success" role="status">
                {message}
              </div>
            )}
            {step === 'email' && field('email', 'Email', { type: 'email', autoComplete: 'email', inputMode: 'email' })}
            {step === 'code' &&
              field('code', 'Mã xác nhận', { type: 'text', autoComplete: 'one-time-code', inputMode: 'numeric', autoFocus: true })}
            {step === 'password' && (
              <>
                {field('newPassword', 'Mật khẩu mới', { type: 'password', autoComplete: 'new-password', autoFocus: true })}
                {field('confirmPassword', 'Xác nhận mật khẩu mới', { type: 'password', autoComplete: 'new-password' })}
              </>
            )}
            <button type="submit" className="btn btn-primary btn-block" disabled={submitting}>
              {submitting && <span className="spinner" aria-hidden="true" />}
              {submitting ? 'Đang xử lý...' : SUBMIT_LABEL[step]}
            </button>
            {step === 'code' && (
              <button type="button" className="btn btn-outline btn-block" onClick={sendCode} disabled={submitting || wait > 0}>
                {wait > 0 ? `Gửi lại mã (${wait}s)` : 'Gửi lại mã'}
              </button>
            )}
          </form>
          <p className="auth-switch">
            {step !== 'email' && (
              <>
                <button type="button" className="btn btn-ghost btn-sm" onClick={restart} disabled={submitting}>
                  Làm lại từ đầu
                </button>{' '}
              </>
            )}
            <Link to="/login">Quay lại đăng nhập</Link>
          </p>
        </div>
      </div>
    </div>
  )
}
