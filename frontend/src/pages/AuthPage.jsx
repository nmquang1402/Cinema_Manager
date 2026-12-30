import { useEffect, useState } from 'react'
import BrandMark from '../components/BrandMark.jsx'
import SiteFooter from '../components/SiteFooter.jsx'
import { apiRequest, errorMessage } from '../lib/api.js'
import { homeForUser } from '../lib/roles.js'

export default function AuthPage({ mode }) {
  const isRegister = mode === 'register'
  const isReset = mode === 'reset-password'
  const [values, setValues] = useState({
    fullName: '',
    email: '',
    phone: '',
    password: '',
    confirmPassword: '',
    otp: '',
    newPassword: '',
    confirmNewPassword: '',
  })
  const [error, setError] = useState('')
  const [success, setSuccess] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [resetStep, setResetStep] = useState('request')
  const [registerStep, setRegisterStep] = useState('form')
  const [resendSeconds, setResendSeconds] = useState(0)

  const otpStep = isReset ? resetStep === 'confirm' : isRegister && registerStep === 'verify'
  const doneStep = isReset ? resetStep === 'done' : isRegister && registerStep === 'done'

  useEffect(() => {
    if (!otpStep || resendSeconds <= 0) return undefined
    const timer = window.setTimeout(() => {
      setResendSeconds((current) => Math.max(0, current - 1))
    }, 1000)
    return () => window.clearTimeout(timer)
  }, [otpStep, resendSeconds])

  function update(event) {
    setValues((current) => ({ ...current, [event.target.name]: event.target.value }))
  }

  async function resendOtp() {
    if (submitting || resendSeconds > 0) return
    setError('')
    setSuccess('')
    setSubmitting(true)
    try {
      const path = isRegister ? '/api/auth/register/resend' : '/api/auth/password-reset/request'
      const fallback = isRegister
        ? 'Nếu thông tin đăng ký còn hiệu lực, mã OTP mới sẽ được gửi trong giây lát'
        : 'Nếu email đã đăng ký, mã OTP sẽ được gửi trong giây lát.'
      const result = await apiRequest(path, {
        method: 'POST',
        body: JSON.stringify({ email: values.email }),
      })
      setSuccess(result.message || fallback)
      setResendSeconds(60)
    } catch (requestError) {
      setError(errorMessage(requestError))
    } finally {
      setSubmitting(false)
    }
  }

  function changeEmail() {
    if (isRegister) setRegisterStep('form')
    else setResetStep('request')
    setResendSeconds(0)
    setError('')
    setSuccess('')
    setValues((current) => ({
      ...current,
      otp: '',
      password: '',
      confirmPassword: '',
      newPassword: '',
      confirmNewPassword: '',
    }))
  }

  async function submit(event) {
    event.preventDefault()
    setError('')
    setSuccess('')
    if (isRegister && registerStep === 'form' && values.password !== values.confirmPassword) {
      setError('Mật khẩu xác nhận không khớp.')
      return
    }
    if (otpStep) {
      if (!/^\d{6}$/.test(values.otp.trim())) {
        setError('Mã OTP phải gồm 6 chữ số.')
        return
      }
      if (isReset && values.newPassword !== values.confirmNewPassword) {
        setError('Mật khẩu mới xác nhận không khớp.')
        return
      }
    }

    setSubmitting(true)
    try {
      if (isReset) {
        if (resetStep === 'request') {
          const result = await apiRequest('/api/auth/password-reset/request', {
            method: 'POST',
            body: JSON.stringify({ email: values.email }),
          })
          setSuccess(result.message || 'Nếu email đã đăng ký, mã OTP sẽ được gửi trong giây lát.')
          setResetStep('confirm')
          setResendSeconds(60)
        } else {
          const result = await apiRequest('/api/auth/password-reset/confirm', {
            method: 'POST',
            body: JSON.stringify({ email: values.email, otp: values.otp.trim(), newPassword: values.newPassword }),
          })
          setSuccess(result.message || 'Đặt lại mật khẩu thành công.')
          setResetStep('done')
          setValues((current) => ({ ...current, otp: '', newPassword: '', confirmNewPassword: '' }))
        }
      } else if (isRegister) {
        if (registerStep === 'form') {
          const result = await apiRequest('/api/auth/register', {
            method: 'POST',
            body: JSON.stringify({
              fullName: values.fullName,
              email: values.email,
              phone: values.phone || null,
              password: values.password,
            }),
          })
          setSuccess(result.message || 'Mã OTP đã được gửi tới email của bạn.')
          setRegisterStep('verify')
          setResendSeconds(60)
          setValues((current) => ({ ...current, password: '', confirmPassword: '' }))
        } else {
          const result = await apiRequest('/api/auth/register/verify', {
            method: 'POST',
            body: JSON.stringify({ email: values.email, otp: values.otp.trim() }),
          })
          setSuccess(result.message || 'Xác thực email thành công. Bạn có thể đăng nhập.')
          setRegisterStep('done')
          setValues((current) => ({ ...current, otp: '' }))
        }
      } else {
        const user = await apiRequest('/api/auth/login', {
          method: 'POST',
          body: JSON.stringify({ email: values.email, password: values.password }),
        })
        window.location.assign(homeForUser(user))
      }
    } catch (requestError) {
      setError(errorMessage(requestError))
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <>
      <main className="auth-page">
        <a className="brand auth-brand" href="/">
          <BrandMark />
          <span>NMQ <small>CINEMA</small></span>
        </a>
        <section className="auth-card">
        <p className="eyebrow">{isRegister ? 'Thành viên NMQ' : isReset ? 'Khôi phục tài khoản' : 'Chào mừng trở lại'}</p>
        <h1>
          {isRegister
            ? registerStep === 'verify' ? 'Xác thực email' : registerStep === 'done' ? 'Đã xác thực email' : 'Tạo tài khoản'
            : isReset ? 'Đặt lại mật khẩu' : 'Đăng nhập'}
        </h1>
        <p className="auth-intro">
          {isRegister
            ? registerStep === 'done'
              ? 'Email đã được xác thực. Bạn có thể đăng nhập ngay.'
              : registerStep === 'verify'
                ? `Nhập mã OTP đã gửi tới ${values.email} để kích hoạt tài khoản.`
                : 'Đăng ký tài khoản khách hàng để khám phá lịch chiếu.'
            : isReset
              ? resetStep === 'done'
                ? 'Mật khẩu đã được cập nhật. Bạn có thể đăng nhập bằng mật khẩu mới.'
                : resetStep === 'confirm'
                  ? `Nhập mã OTP đã gửi tới ${values.email} và mật khẩu mới.`
                  : 'Nhập email đăng ký để nhận mã OTP, sau đó đặt mật khẩu mới.'
              : 'Đăng nhập để đặt vé và quản lý tài khoản NMQ.'}
        </p>
        {doneStep ? (
          <>
            {success && <p className="form-message success-message" role="status">{success}</p>}
            <p className="auth-switch"><a href="/login">Đăng nhập ngay</a></p>
          </>
        ) : (
        <form className="auth-form" onSubmit={submit}>
          {isRegister && registerStep === 'form' && (
            <label>Họ và tên<input name="fullName" autoComplete="name" value={values.fullName} onChange={update} required maxLength={100} /></label>
          )}
          <label>
            {isRegister || isReset ? 'Email' : 'Email hoặc số điện thoại'}
            <input name="email" type={isRegister || isReset ? 'email' : 'text'} autoComplete={isRegister || isReset ? 'email' : 'username'} value={values.email} onChange={update} required disabled={otpStep} maxLength={190} />
          </label>
          {isRegister && registerStep === 'form' && <label>Số điện thoại <span className="optional-label">(không bắt buộc)</span><input name="phone" type="tel" autoComplete="tel" value={values.phone} onChange={update} maxLength={20} /></label>}
          {isReset ? (
            resetStep === 'confirm' && (
              <>
                <label>Mã OTP<input name="otp" inputMode="numeric" autoComplete="one-time-code" value={values.otp} onChange={update} required maxLength={6} pattern="[0-9]{6}" title="Mã OTP gồm 6 chữ số" /></label>
                <label>Mật khẩu mới<input name="newPassword" type="password" autoComplete="new-password" value={values.newPassword} onChange={update} required minLength={8} maxLength={72} /></label>
                <label>Xác nhận mật khẩu mới<input name="confirmNewPassword" type="password" autoComplete="new-password" value={values.confirmNewPassword} onChange={update} required minLength={8} maxLength={72} /></label>
                <div className="button-row">
                  <button className="secondary-button" type="button" onClick={resendOtp} disabled={submitting || resendSeconds > 0}>
                    {resendSeconds > 0 ? `Gửi lại mã (${resendSeconds}s)` : 'Gửi lại mã'}
                  </button>
                  <button className="secondary-button" type="button" onClick={changeEmail} disabled={submitting}>Đổi email khác</button>
                </div>
              </>
            )
          ) : isRegister ? (
            registerStep === 'verify' && (
              <>
                <label>Mã OTP<input name="otp" inputMode="numeric" autoComplete="one-time-code" value={values.otp} onChange={update} required maxLength={6} pattern="[0-9]{6}" title="Mã OTP gồm 6 chữ số" /></label>
                <div className="button-row">
                  <button className="secondary-button" type="button" onClick={resendOtp} disabled={submitting || resendSeconds > 0}>
                    {resendSeconds > 0 ? `Gửi lại mã (${resendSeconds}s)` : 'Gửi lại mã'}
                  </button>
                  <button className="secondary-button" type="button" onClick={changeEmail} disabled={submitting}>Đổi email khác</button>
                </div>
              </>
            )
          ) : (
            <>
              <label>Mật khẩu<input name="password" type="password" autoComplete={isRegister ? 'new-password' : 'current-password'} value={values.password} onChange={update} required minLength={isRegister ? 8 : undefined} maxLength={72} /></label>
              {isRegister && <label>Xác nhận mật khẩu<input name="confirmPassword" type="password" autoComplete="new-password" value={values.confirmPassword} onChange={update} required minLength={8} maxLength={72} /></label>}
            </>
          )}
          {isRegister && registerStep === 'form' && (
            <>
              <label>Mật khẩu<input name="password" type="password" autoComplete="new-password" value={values.password} onChange={update} required minLength={8} maxLength={72} /></label>
              <label>Xác nhận mật khẩu<input name="confirmPassword" type="password" autoComplete="new-password" value={values.confirmPassword} onChange={update} required minLength={8} maxLength={72} /></label>
            </>
          )}
          {error && <p className="form-message error-message" role="alert">{error}</p>}
          {success && <p className="form-message success-message" role="status">{success}</p>}
          <button className="submit-button" type="submit" disabled={submitting}>
            {submitting ? 'Đang xử lý…'
              : isRegister ? (registerStep === 'verify' ? 'Xác nhận email' : 'Tạo tài khoản')
                : isReset ? (resetStep === 'confirm' ? 'Xác nhận OTP' : 'Gửi yêu cầu OTP')
                  : 'Đăng nhập'}
          </button>
        </form>
        )}
        {isRegister && registerStep !== 'done' && (
          <p className="auth-switch">Đã có tài khoản? <a href="/login">Đăng nhập</a></p>
        )}
        {!isRegister && !isReset && (
          <p className="auth-switch">Chưa có tài khoản? <a href="/register">Đăng ký</a></p>
        )}
        {!isRegister && !isReset && <p className="auth-switch"><a href="/reset-password">Quên mật khẩu?</a></p>}
        {isReset && resetStep !== 'done' && <p className="auth-switch"><a href="/login">← Quay lại đăng nhập</a></p>}
        <a className="back-home" href="/">← Trở về trang chủ</a>
        </section>
      </main>
      <SiteFooter />
    </>
  )
}
