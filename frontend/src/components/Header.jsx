import BrandMark from './BrandMark.jsx'
import { homeForUser } from '../lib/roles.js'

export default function Header({ user, onLogout }) {
  const accountHref = user?.roles?.includes('CUSTOMER') ? '/customer' : homeForUser(user)
  return (
    <header className="site-header">
      <a className="brand" href="/" aria-label="NMQ Cinema - Trang chủ">
        <BrandMark />
        <span>NMQ <small>CINEMA</small></span>
      </a>
      <div className="header-account">
        {user ? (
          <>
            <a className="account-link" href={accountHref}>{user.fullName}</a>
            <button className="text-button" type="button" onClick={onLogout}>Đăng xuất</button>
          </>
        ) : (
          <>
            <a className="account-link" href="/login">Đăng nhập</a>
            <a className="register-link" href="/register">Đăng ký</a>
          </>
        )}
      </div>
    </header>
  )
}
