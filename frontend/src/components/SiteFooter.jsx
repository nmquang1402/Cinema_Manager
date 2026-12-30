import BrandMark from './BrandMark.jsx'

export default function SiteFooter() {
  return (
    <footer className="site-footer">
      <div className="footer-main">
        <div className="footer-brand-col">
          <a className="brand footer-brand" href="/">
            <BrandMark />
            <span>NMQ <small>CINEMA</small></span>
          </a>
          <p className="footer-tagline">Chọn phim, chọn ghế, chọn một tối để nhớ. NMQ Cinema giữ chỗ cho bạn.</p>
          <div className="contact-details">
            <span>175 Tây Sơn, Kim Liên, TP. Hà Nội</span>
          </div>
        </div>
        <div className="footer-column">
          <h3>Về NMQ Cinema</h3>
          <a href="/gioi-thieu">Giới thiệu</a>
          <a href="mailto:hello@nmqcinema.vn">Liên hệ</a>
        </div>
        <div className="footer-column">
          <h3>Điều khoản &amp; Hỗ trợ</h3>
          <a href="/dieu-khoan-su-dung">Điều khoản sử dụng</a>
          <a href="/chinh-sach-bao-mat">Chính sách bảo mật</a>
          <a href="/cau-hoi-thuong-gap">Câu hỏi thường gặp</a>
        </div>
        <div className="footer-column">
          <h3>Kết nối với chúng tôi</h3>
          <div className="social-links">
            <a href="https://www.facebook.com/" target="_blank" rel="noreferrer">
              <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path d="M13.5 22v-8h2.7l.4-3.1h-3.1V8.9c0-.9.3-1.5 1.6-1.5h1.6V4.6c-.3 0-1.3-.1-2.4-.1-2.4 0-4 1.4-4 4.1v2.3H7.6V14h2.7v8h3.2Z" /></svg>
              Facebook
            </a>
            <a href="https://www.youtube.com/" target="_blank" rel="noreferrer">
              <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path d="M21.6 7.2c-.2-1-1-1.8-2-2C17.8 4.8 12 4.8 12 4.8s-5.8 0-7.6.4c-1 .2-1.8 1-2 2C2 9 2 12 2 12s0 3 .4 4.8c.2 1 1 1.8 2 2 1.8.4 7.6.4 7.6.4s5.8 0 7.6-.4c1-.2 1.8-1 2-2 .4-1.8.4-4.8.4-4.8s0-3-.4-4.8ZM10 15.2V8.8l5.2 3.2-5.2 3.2Z" /></svg>
              YouTube
            </a>
            <a href="https://www.instagram.com/" target="_blank" rel="noreferrer">
              <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false" fill="none" stroke="currentColor" strokeWidth="1.8"><rect x="3" y="3" width="18" height="18" rx="5" /><circle cx="12" cy="12" r="4" /><circle cx="17.2" cy="6.8" r="1" fill="currentColor" stroke="none" /></svg>
              Instagram
            </a>
            <a href="https://www.tiktok.com/" target="_blank" rel="noreferrer">
              <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path d="M16.6 5c.8.6 1.8 1 2.9 1.1v2.8c-1.2 0-2.3-.4-3.3-1.1v6.5c0 2.8-2.2 5-5 5s-5-2.2-5-5 2.2-5 5-5c.3 0 .7 0 1 .1v2.9c-.3-.1-.7-.2-1-.2-1.2 0-2.2 1-2.2 2.2s1 2.2 2.2 2.2 2.2-1 2.2-2.2V3h2.7c.1.8.5 1.6 1.5 2Z" /></svg>
              TikTok
            </a>
          </div>
          <p className="footer-hotline">Hotline đặt vé: <a href="tel:19001234">1900 1234</a></p>
        </div>
      </div>
      <div className="footer-bottom">
        <span className="copyright">© 2026 NMQ Cinema</span>
        <span className="footer-note">Tất cả các quyền được bảo lưu.</span>
      </div>
    </footer>
  )
}
