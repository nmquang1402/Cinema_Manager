import { useEffect, useState } from 'react'
import FilterMenu from '../components/FilterMenu.jsx'
import Header from '../components/Header.jsx'
import PaymentProviderOptions from '../components/PaymentProviderOptions.jsx'
import SiteFooter from '../components/SiteFooter.jsx'
import { apiRequest, errorMessage, formatDateTime, formatMoney } from '../lib/api.js'
import { movieStatusLabel } from '../lib/movie.js'
import { buildSeatPositions } from '../lib/seatMap.js'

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

export default function MovieDetailPage({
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
