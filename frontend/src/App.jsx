import { useEffect, useState } from 'react'
import AdminWorkspace from './workspaces/AdminWorkspace.jsx'
import CustomerWorkspace from './workspaces/CustomerWorkspace.jsx'
import StaffWorkspace from './workspaces/StaffWorkspace.jsx'
import SiteFooter from './components/SiteFooter.jsx'
import AuthPage from './pages/AuthPage.jsx'
import Dashboard from './pages/Dashboard.jsx'
import HomePage from './pages/HomePage.jsx'
import MovieDetailPage from './pages/MovieDetailPage.jsx'
import PaymentPage from './pages/PaymentPage.jsx'
import PolicyPage from './pages/PolicyPage.jsx'
import { apiRequest, errorMessage } from './lib/api.js'
import { policyPages } from './data/policyPages.js'
import { homeForUser } from './lib/roles.js'

function positiveRouteId(value) {
  if (!/^[1-9]\d*$/.test(value || '')) return null
  const parsed = Number(value)
  return Number.isSafeInteger(parsed) ? parsed : null
}

export default function App() {
  const [user, setUser] = useState(null)
  const [authLoaded, setAuthLoaded] = useState(false)
  const [authError, setAuthError] = useState('')
  const [cinemas, setCinemas] = useState([])
  const [selectedCinemaId, setSelectedCinemaId] = useState(() => {
    try {
      return window.localStorage.getItem('selectedCinemaId') || ''
    } catch {
      return ''
    }
  })
  const [selectedMovieStatus, setSelectedMovieStatus] = useState('')
  const path = window.location.pathname.replace(/\/+$/, '') || '/'
  const movieRoute = path.match(/^\/movies\/(\d+)$/)
  const paymentRoute = path === '/customer/payment'
  const isStaffOrAdmin = user?.roles?.some((role) => role === 'STAFF' || role === 'ADMIN')

  function changeCinema(cinemaId) {
    setSelectedCinemaId(cinemaId)
    try {
      if (cinemaId) window.localStorage.setItem('selectedCinemaId', cinemaId)
      else window.localStorage.removeItem('selectedCinemaId')
    } catch {
      // Ignore storage errors (private mode, tests)
    }
  }

  useEffect(() => {
    apiRequest('/api/customer/cinemas')
      .then((items) => setCinemas(Array.isArray(items) ? items : []))
      .catch(() => {})
  }, [])

  useEffect(() => {
    apiRequest('/api/auth/me')
      .then(setUser)
      .catch((requestError) => {
        if (requestError.status !== 401) setAuthError(errorMessage(requestError))
      })
      .finally(() => setAuthLoaded(true))
  }, [])

  useEffect(() => {
    if (!authLoaded) return
    if (isStaffOrAdmin && (path === '/' || movieRoute)) {
      window.location.replace(homeForUser(user))
    }
  }, [authLoaded, isStaffOrAdmin, path, user])

  async function logout() {
    try {
      await apiRequest('/api/auth/logout', { method: 'POST' })
      setUser(null)
      window.location.assign('/')
    } catch (requestError) {
      setAuthError(errorMessage(requestError))
    }
  }

  if (path === '/login' || path === '/register' || path === '/reset-password') {
    return <AuthPage key={path} mode={path.slice(1)} />
  }
  if (!authLoaded && (path === '/customer' || path === '/staff' || path === '/admin' || movieRoute || paymentRoute)) {
    return (
      <>
        <main className="dashboard-loading">Đang tải tài khoản…</main>
        <SiteFooter />
      </>
    )
  }
  if (isStaffOrAdmin && (path === '/' || movieRoute)) {
    return (
      <>
        <main className="dashboard-loading">Đang chuyển đến không gian tài khoản…</main>
        <SiteFooter />
      </>
    )
  }
  if (path === '/customer' || path === '/staff' || path === '/admin') {
    const role = path.slice(1).toUpperCase()
    return (
      <Dashboard
        user={user}
        role={role}
        onLogout={logout}
      />
    )
  }
  const policyPage = policyPages[path]
  if (policyPage) {
    return <PolicyPage page={policyPage} user={user} onLogout={logout} />
  }
  if (paymentRoute) {
    if (!user?.roles?.includes('CUSTOMER')) {
      return (
        <>
          <main className="payment-page">
            <p className="form-message error-message" role="alert">Trang thanh toán chỉ dành cho khách hàng đã đăng nhập.</p>
            <a className="secondary-button button-link" href="/login">Đăng nhập</a>
          </main>
          <SiteFooter />
        </>
      )
    }
    const params = new URLSearchParams(window.location.search)
    const bookingId = positiveRouteId(params.get('bookingId'))
    const paymentId = positiveRouteId(params.get('paymentId'))
    if (!bookingId || !paymentId) {
      return (
        <>
          <main className="payment-page">
            <p className="form-message error-message" role="alert">Đường dẫn thanh toán không hợp lệ.</p>
          </main>
          <SiteFooter />
        </>
      )
    }
    return (
      <PaymentPage
        bookingId={bookingId}
        paymentId={paymentId}
        user={user}
        onLogout={logout}
      />
    )
  }
  if (movieRoute) {
    return (
      <MovieDetailPage
        movieId={movieRoute[1]}
        user={user}
        onLogout={logout}
        cinemas={cinemas}
        selectedCinemaId={selectedCinemaId}
        onCinemaChange={changeCinema}
      />
    )
  }

  return (
    <>
      {authError && <p className="connection-message" role="alert">{authError}</p>}
      <HomePage
        user={user}
        onLogout={logout}
        cinemas={cinemas}
        selectedCinemaId={selectedCinemaId}
        onCinemaChange={changeCinema}
        selectedMovieStatus={selectedMovieStatus}
        onMovieStatusChange={setSelectedMovieStatus}
      />
    </>
  )
}
