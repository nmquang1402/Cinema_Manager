import { useEffect, useRef, useState } from 'react'
import AdminWorkspace from './AdminWorkspace.jsx'
import CustomerWorkspace from './CustomerWorkspace.jsx'
import PaymentCheckout from './PaymentCheckout.jsx'
import PaymentProviderOptions from './PaymentProviderOptions.jsx'
import StaffWorkspace from './StaffWorkspace.jsx'
import { apiRequest, errorMessage, formatDateTime, formatMoney } from './api.js'
import { policyPages } from './policyPages.js'
import { buildSeatPositions } from './seatMap.js'

const roleLabels = {
  CUSTOMER: 'Khách hàng',
  STAFF: 'Nhân viên',
  ADMIN: 'Quản trị viên',
}

const roleHomes = {
  CUSTOMER: '/',
  STAFF: '/staff',
  ADMIN: '/admin',
}

function BrandMark() {
  // Q cuộn phim: vành reel, 5 lỗ sprocket và đuôi cuộn phim toả ra góc dưới phải.
  return (
    <span className="brand-mark" aria-hidden="true">
      <svg viewBox="0 0 48 48" focusable="false">
        <circle className="q-reel" cx="21" cy="21" r="12.5" />
        <circle className="q-hole" cx="21" cy="12.5" r="1.9" />
        <circle className="q-hole" cx="29.1" cy="18.4" r="1.9" />
        <circle className="q-hole" cx="26" cy="27.8" r="1.9" />
        <circle className="q-hole" cx="16" cy="27.8" r="1.9" />
        <circle className="q-hole" cx="12.9" cy="18.4" r="1.9" />
        <circle className="q-axis" cx="21" cy="21" r="3" />
        <path className="q-tail" d="M30.5 30.5 L39 39" />
      </svg>
    </span>
  )
}

function movieStatusLabel(status) {
  if (status === 'NOW_SHOWING') return 'Đang chiếu'
  if (status === 'COMING_SOON') return 'Sắp chiếu'
  if (status === 'ENDED') return 'Đã hết đợt chiếu'
  if (status === 'UNSCHEDULED') return 'Chưa xếp lịch chiếu'
  return status
}

function homeForUser(user) {
  if (user?.roles?.includes('ADMIN')) return roleHomes.ADMIN
  if (user?.roles?.includes('STAFF')) return roleHomes.STAFF
  if (user?.roles?.includes('CUSTOMER')) return roleHomes.CUSTOMER
  return '/'
}

function FilterMenu({
  cinemas = [],
  selectedCinemaId = '',
  onCinemaChange,
  selectedMovieStatus = '',
  onMovieStatusChange,
  showCinemaSelector = false,
  showStatusSelector = false,
}) {
  if (!showCinemaSelector && !showStatusSelector) return null
  const selectedCinema = cinemas.find((cinema) => String(cinema.id) === String(selectedCinemaId))
  return (
    <div className="filter-menu">
      <nav className="filter-menu-inner" aria-label="Bộ lọc phim">
        <div className="filter-controls">
          {showCinemaSelector && (
            <label className="header-select">
              <span className="header-select-icon" aria-hidden="true">
                <svg viewBox="0 0 24 24" focusable="false">
                  <path d="M12 21s7-5.6 7-11a7 7 0 1 0-14 0c0 5.4 7 11 7 11Zm0-8.5a2.5 2.5 0 1 1 0-5 2.5 2.5 0 0 1 0 5Z" />
                </svg>
              </span>
              <select
                aria-label="Chọn rạp phim"
                value={selectedCinemaId}
                onChange={(event) => onCinemaChange?.(event.target.value)}
              >
                <option value="">Tất cả rạp</option>
                {cinemas.map((cinema) => (
                  <option key={cinema.id} value={String(cinema.id)}>{cinema.name}</option>
                ))}
              </select>
            </label>
          )}
          {showStatusSelector && (
            <label className="header-select">
              <span className="header-select-icon" aria-hidden="true">
                <svg viewBox="0 0 24 24" focusable="false">
                  <path d="M4 5h16v14H4V5Zm3 3v2h2V8H7Zm0 4v2h2v-2H7Zm8-4v2h2V8h-2Zm0 4v2h2v-2h-2ZM7 15v2h2v-2H7Zm8 0v2h2v-2h-2Z" />
                </svg>
              </span>
              <select
                aria-label="Chọn trạng thái phim"
                value={selectedMovieStatus}
                onChange={(event) => onMovieStatusChange?.(event.target.value)}
              >
                <option value="">Đang chiếu &amp; sắp chiếu</option>
                <option value="NOW_SHOWING">Đang chiếu</option>
                <option value="COMING_SOON">Sắp chiếu</option>
              </select>
            </label>
          )}
        </div>
        {showCinemaSelector && selectedCinema?.address && (
          <span className="filter-location" title={selectedCinema.address}>
            <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false">
              <path d="M12 21s7-5.6 7-11a7 7 0 1 0-14 0c0 5.4 7 11 7 11Zm0-8.5a2.5 2.5 0 1 1 0-5 2.5 2.5 0 0 1 0 5Z" />
            </svg>
            {selectedCinema.address}
          </span>
        )}
      </nav>
    </div>
  )
}

function Header({ user, onLogout }) {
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

function SiteFooter() {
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

function HomePage({
  user,
  onLogout,
  cinemas,
  selectedCinemaId,
  onCinemaChange,
  selectedMovieStatus,
  onMovieStatusChange,
}) {
  const [movies, setMovies] = useState([])
  const [favoriteIds, setFavoriteIds] = useState(new Set())
  const [query, setQuery] = useState('')
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(true)
  const [savingFavoriteId, setSavingFavoriteId] = useState(null)
  const searchBoxRef = useRef(null)
  const isCustomer = user?.roles?.includes('CUSTOMER')
  const status = selectedMovieStatus

  useEffect(() => {
    const targetId = window.location.hash.slice(1)
    if (!targetId) return
    window.requestAnimationFrame(() => {
      document.getElementById(targetId)?.scrollIntoView({ behavior: 'smooth' })
    })
  }, [])

  useEffect(() => {
    const controller = new AbortController()
    const params = new URLSearchParams()
    if (query.trim()) params.set('query', query.trim())
    if (status) params.set('status', status)
    const suffix = params.toString() ? `?${params}` : ''
    setLoading(true)
    setError('')
    apiRequest(`/api/customer/movies${suffix}`, { signal: controller.signal })
      .then(setMovies)
      .catch((requestError) => {
        if (requestError.name !== 'AbortError') setError(errorMessage(requestError))
      })
      .finally(() => setLoading(false))
    return () => controller.abort()
  }, [query, status])

  useEffect(() => {
    if (!isCustomer) {
      setFavoriteIds(new Set())
      return
    }
    const controller = new AbortController()
    apiRequest('/api/customer/movies/favorites', { signal: controller.signal })
      .then((favorites) => setFavoriteIds(new Set(favorites.map((movie) => String(movie.id)))))
      .catch((requestError) => {
        if (requestError.name !== 'AbortError') setError(errorMessage(requestError))
      })
    return () => controller.abort()
  }, [isCustomer])

  function scrollSearchToTop() {
    const box = searchBoxRef.current
    if (!box) return
    const header = document.querySelector('.site-header')
    const headerHeight = header ? header.getBoundingClientRect().height : 0
    const top = box.getBoundingClientRect().top + window.scrollY - headerHeight - 12
    if (window.scrollY > Math.max(0, top)) {
      window.scrollTo({ top: Math.max(0, top), behavior: 'smooth' })
    }
  }

  async function toggleFavorite(movie) {
    const movieKey = String(movie.id)
    const isFavorite = favoriteIds.has(movieKey)
    setSavingFavoriteId(movieKey)
    setError('')
    try {
      await apiRequest(`/api/customer/movies/${movie.id}/favorite`, {
        method: isFavorite ? 'DELETE' : 'POST',
      })
      setFavoriteIds((current) => {
        const next = new Set(current)
        if (isFavorite) next.delete(movieKey)
        else next.add(movieKey)
        return next
      })
    } catch (requestError) {
      setError(errorMessage(requestError))
    } finally {
      setSavingFavoriteId(null)
    }
  }

  return (
    <>
      <Header user={user} onLogout={onLogout} />
      <FilterMenu
        cinemas={cinemas}
        selectedCinemaId={selectedCinemaId}
        onCinemaChange={onCinemaChange}
        selectedMovieStatus={selectedMovieStatus}
        onMovieStatusChange={onMovieStatusChange}
        showCinemaSelector
        showStatusSelector
      />
      <main>
        <section className="home-hero">
          <div className="home-hero-copy">
            <p className="hero-kicker">NMQ Cinema</p>
            <h1>Màn bạc không chờ ai.</h1>
            <p className="hero-lede">Chọn phim, chọn ghế, chọn tối nay. Giữ chỗ 10 phút, thanh toán xong là bước vào rạp.</p>
          </div>
          <div className="home-hero-art" aria-hidden="true">
            <span className="hero-mark">Q</span>
            <svg className="hero-reel" viewBox="0 0 48 48" focusable="false">
              <circle className="q-reel" cx="21" cy="21" r="12.5" />
              <circle className="q-hole" cx="21" cy="12.5" r="1.9" />
              <circle className="q-hole" cx="29.1" cy="18.4" r="1.9" />
              <circle className="q-hole" cx="26" cy="27.8" r="1.9" />
              <circle className="q-hole" cx="16" cy="27.8" r="1.9" />
              <circle className="q-hole" cx="12.9" cy="18.4" r="1.9" />
              <circle className="q-axis" cx="21" cy="21" r="3" />
              <path className="q-tail" d="M30.5 30.5 L39 39" />
            </svg>
          </div>
        </section>
        <section className="movies-section" id="phim">
          <div className="section-head">
            <div>
              <p className="section-kicker">Phim tại NMQ</p>
              <h2>Đang chiếu &amp; sắp chiếu</h2>
            </div>
            <label className="catalog-search" ref={searchBoxRef}>
              <span className="catalog-search-icon" aria-hidden="true">
                <svg viewBox="0 0 24 24" focusable="false"><path d="M10.5 4a6.5 6.5 0 1 0 3.9 11.7l4.2 4.2 1.4-1.4-4.2-4.2A6.5 6.5 0 0 0 10.5 4Zm0 2a4.5 4.5 0 1 1 0 9 4.5 4.5 0 0 1 0-9Z" /></svg>
              </span>
              <input
                value={query}
                onChange={(event) => setQuery(event.target.value)}
                onFocus={scrollSearchToTop}
                onPointerDown={scrollSearchToTop}
                placeholder="Tìm phim theo tên…"
                aria-label="Tìm phim"
              />
            </label>
          </div>
          {error && <p className="form-message error-message" role="alert">{error}</p>}
          {loading && <p className="empty-state">Đang tải phim…</p>}
          {!loading && movies.length === 0 && <p className="empty-state">Chưa có phim phù hợp.</p>}
          <div className="movie-grid">
            {movies.map((movie) => (
              <article className="movie-card" key={movie.id}>
                {movie.poster_url
                  ? <img className="movie-poster" src={movie.poster_url} alt={`Áp phích phim ${movie.title}`} loading="lazy" />
                  : <div className="movie-poster poster-placeholder" aria-hidden="true">NMQ</div>}
                <div className="movie-copy">
                  <span className={`movie-status${movie.status === 'COMING_SOON' ? ' upcoming' : ''}`}>
                    {movieStatusLabel(movie.status)}
                  </span>
                  <h3>{movie.title}</h3>
                  <p className="movie-meta">
                    <span>{movie.genres || 'Chưa phân loại'}</span>
                    <span>{movie.duration_minutes} phút</span>
                  </p>
                  <div className="movie-actions">
                    <a className="submit-button compact button-link" href={`/movies/${movie.id}#lich-chieu`}>Mua vé</a>
                    <a className="secondary-button button-link" href={`/movies/${movie.id}`}>Xem chi tiết</a>
                    {isCustomer && (
                      <button
                        className="text-button favorite-button"
                        type="button"
                        disabled={savingFavoriteId === String(movie.id)}
                        aria-pressed={favoriteIds.has(String(movie.id))}
                        onClick={() => toggleFavorite(movie)}
                      >
                        {favoriteIds.has(String(movie.id)) ? 'Bỏ lưu' : 'Lưu phim'}
                      </button>
                    )}
                  </div>
                </div>
              </article>
            ))}
          </div>
        </section>
      </main>
      <SiteFooter />
    </>
  )
}

function getTrailerDisplay(trailerUrl) {
  if (!trailerUrl) return null
  try {
    const url = new URL(trailerUrl)
    if (!['http:', 'https:'].includes(url.protocol)) return null
    const host = url.hostname.toLowerCase().replace(/^www\./, '')
    let videoId

    if (host === 'youtu.be') {
      videoId = url.pathname.split('/').filter(Boolean)[0]
    } else if (['youtube.com', 'm.youtube.com', 'youtube-nocookie.com'].includes(host)) {
      videoId = url.searchParams.get('v') || url.pathname.match(/^\/(?:embed|shorts|live)\/([^/]+)/)?.[1]
    }
    if (videoId) {
      return { type: 'embed', source: `https://www.youtube-nocookie.com/embed/${encodeURIComponent(videoId)}` }
    }

    if (['vimeo.com', 'player.vimeo.com'].includes(host)) {
      const vimeoId = url.pathname.split('/').filter(Boolean).pop()
      if (/^\d+$/.test(vimeoId || '')) {
        return { type: 'embed', source: `https://player.vimeo.com/video/${vimeoId}` }
      }
    }

    if (/\.(mp4|webm|ogg)$/i.test(url.pathname)) {
      return { type: 'video', source: url.href }
    }
    return { type: 'link', source: url.href }
  } catch {
    return null
  }
}

function MovieDetailPage({
  movieId,
  user,
  onLogout,
  cinemas,
  selectedCinemaId,
  onCinemaChange,
}) {
  const [movie, setMovie] = useState(null)
  const [showtimes, setShowtimes] = useState([])
  const [date, setDate] = useState('')
  const [showtimeId, setShowtimeId] = useState('')
  const [seatMap, setSeatMap] = useState(null)
  const [selectedSeatIds, setSelectedSeatIds] = useState([])
  const [activeBooking, setActiveBooking] = useState(null)
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState(false)
  const [isFavorite, setIsFavorite] = useState(false)
  const isCustomer = user?.roles?.includes('CUSTOMER')
  const seats = seatMap?.seats || []
  const seatPositions = buildSeatPositions(seatMap)
  const selectedShowtime = showtimes.find((showtime) => String(showtime.id) === String(showtimeId))
  const selectedSeats = seats.filter((seat) => selectedSeatIds.includes(Number(seat.seat_id)))
  const totalPrice = selectedSeats.reduce((total, seat) => total + Number(seat.price_vnd || 0), 0)
  const trailer = getTrailerDisplay(movie?.trailer_url)

  useEffect(() => {
    const controller = new AbortController()
    setLoading(true)
    setError('')
    apiRequest('/api/customer/movies', { signal: controller.signal })
      .then((items) => {
        const foundMovie = items.find((item) => String(item.id) === String(movieId))
        if (!foundMovie) setError('Không tìm thấy phim hoặc phim không còn được hiển thị.')
        setMovie(foundMovie || null)
      })
      .catch((requestError) => {
        if (requestError.name !== 'AbortError') setError(errorMessage(requestError))
      })
      .finally(() => setLoading(false))
    return () => controller.abort()
  }, [movieId])

  useEffect(() => {
    if (!isCustomer) {
      setIsFavorite(false)
      return
    }
    const controller = new AbortController()
    apiRequest('/api/customer/movies/favorites', { signal: controller.signal })
      .then((favorites) => {
        setIsFavorite(favorites.some((favorite) => String(favorite.id) === String(movieId)))
      })
      .catch((requestError) => {
        if (requestError.name !== 'AbortError') setError(errorMessage(requestError))
      })
    return () => controller.abort()
  }, [isCustomer, movieId])

  useEffect(() => {
    if (!movieId) return
    const params = new URLSearchParams({ movieId })
    if (date) params.set('date', date)
    if (selectedCinemaId) params.set('cinemaId', selectedCinemaId)
    apiRequest(`/api/customer/showtimes?${params}`)
      .then((items) => {
        setShowtimes(items)
        setShowtimeId('')
        setSeatMap(null)
        setSelectedSeatIds([])
      })
      .catch((requestError) => setError(errorMessage(requestError)))
  }, [movieId, date, selectedCinemaId])

  useEffect(() => {
    if (!showtimeId) {
      setSeatMap(null)
      setSelectedSeatIds([])
      return
    }
    apiRequest(`/api/customer/showtimes/${showtimeId}/seats`)
      .then((nextSeatMap) => {
        setSeatMap(nextSeatMap)
        setSelectedSeatIds([])
      })
      .catch((requestError) => setError(errorMessage(requestError)))
  }, [showtimeId])

  useEffect(() => {
    if (movie && window.location.hash === '#lich-chieu') {
      document.getElementById('lich-chieu')?.scrollIntoView({ behavior: 'smooth' })
    }
  }, [movie])

  function toggleSeat(seat) {
    if (seat.status !== 'AVAILABLE') return
    if (!isCustomer) {
      if (!user) window.location.assign('/login')
      else setError('Chỉ tài khoản khách hàng mới có thể đặt vé.')
      return
    }
    const seatId = Number(seat.seat_id)
    if (selectedSeatIds.includes(seatId)) {
      setSelectedSeatIds((current) => current.filter((id) => id !== seatId))
      setError('')
      return
    }
    if (selectedSeatIds.length >= 10) {
      setError('Mỗi đơn chỉ được chọn tối đa 10 ghế.')
      return
    }
    setSelectedSeatIds((current) => [...current, seatId])
    setError('')
  }

  async function createBooking() {
    if (!selectedSeatIds.length || !isCustomer) return
    setBusy(true)
    setError('')
    setMessage('')
    try {
      const booking = await apiRequest('/api/customer/bookings', {
        method: 'POST',
        body: JSON.stringify({ showtimeId: Number(showtimeId), seatIds: selectedSeatIds }),
      })
      setActiveBooking(booking)
      setSelectedSeatIds([])
      setMessage(`Đã giữ ghế. Mã đơn ${booking.booking_code}; thanh toán trong 10 phút.`)
      setSeatMap(await apiRequest(`/api/customer/showtimes/${showtimeId}/seats`))
    } catch (requestError) {
      setError(errorMessage(requestError))
    } finally {
      setBusy(false)
    }
  }

  async function toggleFavorite() {
    if (!movie || !isCustomer) return
    setBusy(true)
    setError('')
    setMessage('')
    try {
      await apiRequest(`/api/customer/movies/${movie.id}/favorite`, {
        method: isFavorite ? 'DELETE' : 'POST',
      })
      setIsFavorite((current) => !current)
      setMessage(isFavorite ? 'Đã bỏ lưu phim.' : 'Đã lưu phim.')
    } catch (requestError) {
      setError(errorMessage(requestError))
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <Header user={user} onLogout={onLogout} />
      <FilterMenu
        cinemas={cinemas}
        selectedCinemaId={selectedCinemaId}
        onCinemaChange={onCinemaChange}
        showCinemaSelector
      />
      <main className="movie-detail-page">
        <a className="back-home" href="/#phim">← Trở về danh sách phim</a>
        {loading && <p className="empty-state">Đang tải thông tin phim…</p>}
        {error && <p className="form-message error-message" role="alert">{error}</p>}
        {!loading && movie && (
          <>
            <section className="movie-detail-hero">
              <div className="movie-details">
                {movie.poster_url
                  ? <img src={movie.poster_url} alt={`Áp phích phim ${movie.title}`} />
                  : <div className="movie-detail-placeholder">NMQ</div>}
                <div className="movie-detail-copy">
                  <span className={`movie-status${movie.status === 'COMING_SOON' ? ' upcoming' : ''}`}>
                    {movieStatusLabel(movie.status)}
                  </span>
                  <h1>{movie.title}</h1>
                  <p className="movie-meta">
                    <span>{movie.genres || 'Chưa phân loại'}</span>
                    <span>{movie.duration_minutes} phút</span>
                  </p>
                  {movie.release_date && <p>Ngày phát hành: {String(movie.release_date).slice(0, 10)}</p>}
                  {movie.directors && <p>Đạo diễn: {movie.directors}</p>}
                  {movie.actors && <p>Diễn viên: {movie.actors}</p>}
                  <p className="movie-synopsis">{movie.synopsis || 'Thông tin phim đang được cập nhật.'}</p>
                  {isCustomer && (
                    <button className="secondary-button" type="button" disabled={busy} onClick={toggleFavorite}>
                      {isFavorite ? 'Bỏ lưu' : 'Lưu phim'}
                    </button>
                  )}
                </div>
              </div>
              <section className="trailer-section" aria-label="Trailer phim">
                <h2>Trailer</h2>
                {trailer?.type === 'embed' && (
                  <div className="trailer-frame">
                    <iframe
                      src={trailer.source}
                      title={`Trailer phim ${movie.title}`}
                      allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share"
                      allowFullScreen
                      loading="lazy"
                      referrerPolicy="strict-origin-when-cross-origin"
                    />
                  </div>
                )}
                {trailer?.type === 'video' && <video className="trailer-video" controls preload="metadata" src={trailer.source}>Trình duyệt không hỗ trợ phát video.</video>}
                {trailer?.type === 'link' && <a className="secondary-button button-link trailer-link" href={trailer.source} target="_blank" rel="noreferrer">Mở trailer trong tab mới</a>}
                {!trailer && <p className="empty-state">Phim chưa có trailer.</p>}
              </section>
            </section>

            <section className="showtime-section" id="lich-chieu">
              <div className="showtime-heading">
                <div><h2>Lịch chiếu &amp; sơ đồ ghế</h2></div>
                <label className="field">
                  Lọc theo ngày
                  <input type="date" value={date} onChange={(event) => setDate(event.target.value)} />
                </label>
                {date && <button className="link-button" type="button" onClick={() => setDate('')}>Xem tất cả ngày</button>}
              </div>
              {error && <p className="form-message error-message" role="alert">{error}</p>}
              {message && <p className="form-message success-message" role="status">{message}</p>}
              <div className="public-showtime-list">
                {showtimes.map((showtime) => (
                  <button
                    className={`showtime-option${String(showtime.id) === String(showtimeId) ? ' selected' : ''}`}
                    key={showtime.id}
                    type="button"
                    disabled={Boolean(activeBooking)}
                    onClick={() => setShowtimeId(String(showtime.id))}
                  >
                    <strong>{formatDateTime(showtime.starts_at)}</strong>
                    <span>{showtime.cinema_name} · {showtime.auditorium_name}</span>
                    <small>Thường {formatMoney(showtime.regular_price_vnd)} · VIP {formatMoney(showtime.vip_price_vnd)}</small>
                  </button>
                ))}
                {showtimes.length === 0 && <p className="empty-state">Chưa có suất chiếu phù hợp. Hãy chọn ngày khác hoặc quay lại sau.</p>}
              </div>
              {activeBooking && (
                <PaymentProviderOptions
                  booking={activeBooking}
                  onClose={() => setActiveBooking(null)}
                />
              )}
              {selectedShowtime && (
                <div className="public-seat-panel">
                  <div className="seat-heading">
                    <div><h3>{selectedShowtime.cinema_name} · {selectedShowtime.auditorium_name}</h3></div>
                    <span>{seats.length} ghế</span>
                  </div>
                  <p className="screen-label">MÀN HÌNH</p>
                  <div
                    className="public-seat-grid"
                    role="grid"
                    aria-label="Sơ đồ ghế"
                    data-seat-rows={seatMap?.seat_rows}
                    data-seat-columns={seatMap?.seat_columns}
                    style={{ gridTemplateColumns: `repeat(${seatMap?.seat_columns || 1}, minmax(0, 1fr))` }}
                  >
                    {seatPositions.map(({ row, column, seat }) => {
                      if (!seat) {
                        return <span className="public-seat public-seat-empty" key={`empty-${row}-${column}`} aria-hidden="true" />
                      }
                      const selected = selectedSeatIds.includes(Number(seat.seat_id))
                      return (
                        <button
                          className={`public-seat ${seat.status.toLowerCase()} ${seat.seat_type.toLowerCase()}${selected ? ' selected' : ''}`}
                          key={seat.seat_id}
                          type="button"
                          disabled={seat.status !== 'AVAILABLE'}
                          aria-label={`Ghế ${seat.seat_code}, ${seat.status === 'AVAILABLE' ? 'còn trống' : 'đã có người chọn'}`}
                          title={`${seat.seat_code} · ${formatMoney(seat.price_vnd)}`}
                          onClick={() => toggleSeat(seat)}
                        >
                          <span>{seat.seat_code}</span>
                        </button>
                      )
                    })}
                  </div>
                  <div className="seat-legend">
                    <span><i className="seat-dot available" /> Trống</span>
                    <span><i className="seat-dot vip" /> VIP</span>
                    <span><i className="seat-dot booked" /> Đã đặt</span>
                    <span><i className="seat-dot selected" /> Đang chọn</span>
                  </div>
                  {!user && <p className="login-required">Bạn có thể xem sơ đồ ghế. Đăng nhập để chọn ghế và thanh toán.</p>}
                  {isCustomer && selectedSeats.length > 0 && (
                    <div className="selection-summary">
                      <p>Ghế đã chọn: <strong>{selectedSeats.map((seat) => seat.seat_code).join(', ')}</strong></p>
                      <p>Tổng tiền: <strong>{formatMoney(totalPrice)}</strong></p>
                      {!activeBooking
                        ? <button className="submit-button" type="button" disabled={busy} onClick={createBooking}>{busy ? 'Đang xử lý…' : 'Giữ ghế & tạo đơn'}</button>
                        : <p className="helper-text">Hãy hoàn tất đơn đang giữ trước khi chọn vé khác.</p>}
                    </div>
                  )}
                </div>
              )}
            </section>
          </>
        )}
      </main>
      <SiteFooter />
    </>
  )
}

function positiveRouteId(value) {
  if (!/^[1-9]\d*$/.test(value || '')) return null
  const parsed = Number(value)
  return Number.isSafeInteger(parsed) ? parsed : null
}

function CustomerPaymentPage({
  bookingId,
  paymentId,
  user,
  onLogout,
}) {
  const [booking, setBooking] = useState(null)
  const [error, setError] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    apiRequest(`/api/customer/bookings/${bookingId}`, { signal: controller.signal })
      .then((result) => {
        if (String(result.id) !== String(bookingId)) {
          throw new Error('Đơn đặt vé không khớp với đường dẫn thanh toán.')
        }
        setBooking(result)
      })
      .catch((requestError) => {
        if (requestError.name !== 'AbortError') setError(errorMessage(requestError))
      })
    return () => controller.abort()
  }, [bookingId])

  return (
    <>
      <Header user={user} onLogout={onLogout} />
      <main className="payment-page">
        <a className="back-home" href="/customer">← Trở về tài khoản khách hàng</a>
        {error && <p className="form-message error-message" role="alert">{error}</p>}
        {!error && !booking && <p className="empty-state">Đang tải đơn đặt vé…</p>}
        {booking && (
          <PaymentCheckout
            booking={booking}
            paymentId={paymentId}
            navigateToTickets={() => window.location.assign('/customer?tab=tickets')}
          />
        )}
      </main>
      <SiteFooter />
    </>
  )
}

function AuthPage({ mode }) {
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

function Dashboard({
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

function PolicyPage({ page, user, onLogout }) {
  return (
    <>
      <Header user={user} onLogout={onLogout} />
      <main className="policy-page">
        <a className="back-home" href="/">← Về trang chủ</a>
        <h1>{page.title}</h1>
        <p className="policy-updated">Cập nhật lần cuối: {page.updated}</p>
        {page.intro && <p className="policy-intro">{page.intro}</p>}
        {page.sections.map((section) => (
          <section className="policy-section" key={section.heading}>
            <h2>{section.heading}</h2>
            {(section.paragraphs || []).map((paragraph) => (
              <p key={paragraph}>{paragraph}</p>
            ))}
            {section.bullets && (
              <ul>
                {section.bullets.map((item) => <li key={item}>{item}</li>)}
              </ul>
            )}
          </section>
        ))}
      </main>
      <SiteFooter />
    </>
  )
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
      <CustomerPaymentPage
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
