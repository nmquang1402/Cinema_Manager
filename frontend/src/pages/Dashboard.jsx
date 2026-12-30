import { useEffect } from 'react'
import BrandMark from '../components/BrandMark.jsx'
import SiteFooter from '../components/SiteFooter.jsx'
import AdminWorkspace from '../workspaces/AdminWorkspace.jsx'
import CustomerWorkspace from '../workspaces/CustomerWorkspace.jsx'
import StaffWorkspace from '../workspaces/StaffWorkspace.jsx'
import { homeForUser, roleLabels } from '../lib/roles.js'

export default function Dashboard({
  user,
  role,
  onLogout,
}) {
  const hasRole = user?.roles?.includes(role) || (role === 'STAFF' && user?.roles?.includes('ADMIN'))

  useEffect(() => {
    if (!user) window.location.replace('/login')
    else if (!hasRole) window.location.replace(homeForUser(user))
  }, [hasRole, user])

  if (!user || !hasRole) {
    return (
      <>
        <main className="dashboard-loading">Đang mở không gian tài khoản…</main>
        <SiteFooter />
      </>
    )
  }
  const Workspace = role === 'CUSTOMER'
    ? CustomerWorkspace
    : role === 'STAFF'
      ? StaffWorkspace
      : AdminWorkspace

  return (
    <>
      <div className="dashboard-shell">
        <header className="dashboard-header">
          <a className="brand" href="/"><BrandMark /><span>NMQ <small>CINEMA</small></span></a>
          <div className="dashboard-user">
            <div><strong>{user.fullName}</strong><span>{roleLabels[role]}</span></div>
            <button className="text-button" type="button" onClick={onLogout}>Đăng xuất</button>
          </div>
        </header>
        <main className="dashboard-main">
          <Workspace />
          <a className="back-home dashboard-back" href="/">← Về trang chủ</a>
        </main>
      </div>
      <SiteFooter />
    </>
  )
}
