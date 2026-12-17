import { useEffect, useMemo, useState } from 'react'
import { apiRequest, errorMessage, formatDateTime, formatMoney } from './api.js'
import PaymentProviderOptions from './PaymentProviderOptions.jsx'
import { buildSeatPositions } from './seatMap.js'

const today = () => new Date().toLocaleDateString('en-CA', { timeZone: 'Asia/Ho_Chi_Minh' })

function SectionMessage({ error, message }) {
  return (
    <>
      {error && <p className="form-message error-message" role="alert">{error}</p>}
      {message && <p className="form-message success-message" role="status">{message}</p>}
    </>
  )
}

export default function CustomerWorkspace({
  initialTab = 'booking',
  showBooking = true,
  navigateToPayment,
}) {
  const [tab, setTab] = useState(initialTab === 'booking' && !showBooking ? 'bookings' : initialTab)
  const [movies, setMovies] = useState([])
  const [showtimes, setShowtimes] = useState([])
  const [seatMap, setSeatMap] = useState(null)
  const [bookings, setBookings] = useState([])
  const [tickets, setTickets] = useState([])
  const [favorites, setFavorites] = useState([])
  const [movieId, setMovieId] = useState(new URLSearchParams(window.location.search).get('movieId') || '')
  const [showtimeId, setShowtimeId] = useState('')
  const [date, setDate] = useState(today())
  const [selectedSeatIds, setSelectedSeatIds] = useState([])
  const [payingBookingId, setPayingBookingId] = useState(null)
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [busy, setBusy] = useState(false)

  const selectedMovie = useMemo(
    () => movies.find((movie) => String(movie.id) === String(movieId)),
    [movieId, movies],
  )
  const seats = seatMap?.seats || []
  const seatPositions = buildSeatPositions(seatMap)
  const tabs = showBooking
    ? [
      ['booking', 'Đặt vé'],
      ['bookings', 'Đơn đặt vé'],
      ['tickets', 'Vé của tôi'],
      ['favorites', 'Phim đã lưu'],
    ]
    : [
      ['bookings', 'Đơn đặt vé'],
      ['tickets', 'Vé của tôi'],
      ['favorites', 'Phim đã lưu'],
    ]

  async function loadAccountData() {
    const [nextBookings, nextTickets, nextFavorites] = await Promise.all([
      apiRequest('/api/customer/bookings'),
      apiRequest('/api/customer/tickets'),
      apiRequest('/api/customer/movies/favorites'),
    ])
    setBookings(nextBookings)
    setTickets(nextTickets)
    setFavorites(nextFavorites)
  }

  useEffect(() => {
    apiRequest('/api/customer/movies')
      .then((items) => {
        setMovies(items)
        if (!movieId && items.length) setMovieId(String(items[0].id))
      })
      .catch((requestError) => setError(errorMessage(requestError)))
    loadAccountData().catch((requestError) => setError(errorMessage(requestError)))
  }, [])

  useEffect(() => {
    if (!movieId || !date) {
      setShowtimes([])
      setShowtimeId('')
      setSeatMap(null)
      return
    }
    const params = new URLSearchParams({ movieId, date })
    apiRequest(`/api/customer/showtimes?${params}`)
      .then((items) => {
        setShowtimes(items)
        setShowtimeId('')
        setSeatMap(null)
        setSelectedSeatIds([])
      })
      .catch((requestError) => setError(errorMessage(requestError)))
  }, [movieId, date])

  useEffect(() => {
    if (!showtimeId) {
      setSeatMap(null)
      setSelectedSeatIds([])
      return
    }
    apiRequest(`/api/customer/showtimes/${showtimeId}/seats`)
      .then(setSeatMap)
      .catch((requestError) => setError(errorMessage(requestError)))
  }, [showtimeId])

  async function runAction(action, successMessage) {
    setError('')
    setMessage('')
    setBusy(true)
    try {
      await action()
      if (successMessage) setMessage(successMessage)
    } catch (requestError) {
      setError(errorMessage(requestError))
    } finally {
      setBusy(false)
    }
  }

  function toggleSeat(seat) {
    if (seat.status !== 'AVAILABLE') return
    const id = Number(seat.seat_id)
    if (selectedSeatIds.includes(id)) {
      setSelectedSeatIds((current) => current.filter((value) => value !== id))
      setError('')
      return
    }
    if (selectedSeatIds.length >= 10) {
      setError('Mỗi đơn chỉ được chọn tối đa 10 ghế.')
      return
    }
    setSelectedSeatIds((current) => [...current, id])
    setError('')
  }

  async function createBooking() {
    if (!showtimeId || selectedSeatIds.length === 0) {
      setError('Hãy chọn suất chiếu và ít nhất một ghế.')
      return
    }
    await runAction(async () => {
      const booking = await apiRequest('/api/customer/bookings', {
        method: 'POST',
        body: JSON.stringify({ showtimeId: Number(showtimeId), seatIds: selectedSeatIds }),
      })
      setSelectedSeatIds([])
      setMessage(`Đã giữ ghế. Mã đặt vé: ${booking.booking_code}. Vui lòng thanh toán trong 10 phút.`)
      await Promise.all([loadAccountData(), apiRequest(`/api/customer/showtimes/${showtimeId}/seats`).then(setSeatMap)])
    })
  }

  async function cancelBooking(bookingId) {
    await runAction(async () => {
      await apiRequest(`/api/customer/bookings/${bookingId}`, { method: 'DELETE' })
      await loadAccountData()
      setMessage('Đã hủy đơn đặt vé.')
    })
  }

  async function toggleFavorite(movie) {
    const isFavorite = favorites.some((item) => String(item.id) === String(movie.id))
    await runAction(async () => {
      await apiRequest(`/api/customer/movies/${movie.id}/favorite`, {
        method: isFavorite ? 'DELETE' : 'POST',
      })
      setFavorites((current) => (
        isFavorite
          ? current.filter((item) => String(item.id) !== String(movie.id))
          : [...current, movie]
      ))
    }, isFavorite ? 'Đã bỏ lưu phim.' : 'Đã lưu phim.')
  }

  function selectMovie(id) {
    setMovieId(String(id))
  }

  return (
    <div className="workspace-content">
      <nav className="workspace-tabs" aria-label="Chức năng khách hàng">
        {tabs.map(([value, label]) => (
          <button className={tab === value ? 'active' : ''} key={value} onClick={() => setTab(value)} type="button">
            {label}
          </button>
        ))}
      </nav>
      <SectionMessage error={error} message={message} />

      {tab === 'booking' && (
        <div className="workspace-columns">
          <section className="panel">
            <div className="panel-heading">
              <div><p className="eyebrow">CHỌN NỘI DUNG</p><h2>Phim & suất chiếu</h2></div>
            </div>
            <label className="field">
              Phim
              <select value={movieId} onChange={(event) => selectMovie(event.target.value)}>
                {movies.map((movie) => <option key={movie.id} value={movie.id}>{movie.title} · {movie.status}</option>)}
              </select>
            </label>
            {selectedMovie && (
              <div className="selected-movie">
                {selectedMovie.poster_url && <img src={selectedMovie.poster_url} alt="" />}
                <div>
                  <strong>{selectedMovie.title}</strong>
                  <p>{selectedMovie.genres || 'Chưa phân loại'} · {selectedMovie.duration_minutes} phút</p>
                  <p>{selectedMovie.synopsis}</p>
                </div>
                <button
                  className="secondary-button"
                  type="button"
                  disabled={busy}
                  onClick={() => toggleFavorite(selectedMovie)}
                >
                  {favorites.some((item) => String(item.id) === String(selectedMovie.id)) ? 'Bỏ lưu' : 'Lưu phim'}
                </button>
              </div>
            )}
            <label className="field">
              Ngày chiếu
              <input type="date" min={today()} value={date} onChange={(event) => setDate(event.target.value)} />
            </label>
            <div className="showtime-list">
              {showtimes.map((item) => (
                <button
                  type="button"
                  className={`showtime-option${String(item.id) === String(showtimeId) ? ' selected' : ''}`}
                  key={item.id}
                  onClick={() => setShowtimeId(String(item.id))}
                >
                  <strong>{formatDateTime(item.starts_at)}</strong>
                  <span>{item.cinema_name} · {item.auditorium_name}</span>
                  <small>Ghế thường {formatMoney(item.regular_price_vnd)} · VIP {formatMoney(item.vip_price_vnd)}</small>
                </button>
              ))}
              {showtimes.length === 0 && <p className="empty-state">Không có suất chiếu vào ngày này.</p>}
            </div>
          </section>

          <section className="panel">
            <div className="panel-heading">
              <div><p className="eyebrow">SƠ ĐỒ GHẾ</p><h2>{seats.length ? `${selectedSeatIds.length} ghế đang chọn` : 'Chọn suất chiếu để xem ghế'}</h2></div>
            </div>
            {seatMap && (
              <>
                <div className="screen-label">MÀN HÌNH</div>
                <div
                  className="seat-grid"
                  role="grid"
                  aria-label="Sơ đồ ghế"
                  data-seat-rows={seatMap.seat_rows}
                  data-seat-columns={seatMap.seat_columns}
                  style={{ gridTemplateColumns: `repeat(${seatMap.seat_columns}, minmax(0, 1fr))` }}
                >
                  {seatPositions.map(({ row, column, seat }) => {
                    if (!seat) {
                      return <span className="seat seat-empty" key={`empty-${row}-${column}`} aria-hidden="true" />
                    }
                    const selected = selectedSeatIds.includes(Number(seat.seat_id))
                    return (
                      <button
                        key={seat.seat_id}
                        type="button"
                        disabled={seat.status !== 'AVAILABLE'}
                        className={`seat ${seat.status.toLowerCase()} ${seat.seat_type.toLowerCase()}${selected ? ' selected' : ''}`}
                        title={`${seat.seat_code} · ${seat.status} · ${formatMoney(seat.price_vnd)}`}
                        aria-label={seat.seat_code}
                        onClick={() => toggleSeat(seat)}
                      >
                        {seat.seat_code}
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
                <button className="submit-button" type="button" disabled={busy || selectedSeatIds.length === 0} onClick={createBooking}>
                  {busy ? 'Đang xử lý…' : 'Giữ ghế & tạo đơn'}
                </button>
                <p className="helper-text">Ghế được giữ tối đa 10 phút. Thanh toán trong mục “Đơn đặt vé”.</p>
              </>
            )}
          </section>
        </div>
      )}

      {tab === 'bookings' && (
        <section className="panel">
          <div className="panel-heading"><div><p className="eyebrow">TÀI KHOẢN CỦA BẠN</p><h2>Đơn đặt vé</h2></div></div>
          <div className="record-list">
            {bookings.map((booking) => (
              <article className="record-card" key={booking.id}>
                <div>
                  <strong>{booking.movie_title}</strong>
                  <p>{booking.booking_code} · {booking.cinema_name} · {booking.auditorium_name}</p>
                  <p>{formatMoney(booking.total_amount_vnd)} · {booking.status} {booking.expires_at ? `· Hết hạn ${formatDateTime(booking.expires_at)}` : ''}</p>
                </div>
                {booking.status === 'PENDING' && (
                  <div className="button-row">
                    <button className="submit-button compact" type="button" disabled={busy} onClick={() => setPayingBookingId(
                      String(payingBookingId) === String(booking.id) ? null : booking.id,
                    )}>{String(payingBookingId) === String(booking.id) ? 'Đóng thanh toán' : 'Thanh toán'}</button>
                    <button className="secondary-button" type="button" disabled={busy} onClick={() => cancelBooking(booking.id)}>Hủy đơn</button>
                  </div>
                )}
                {booking.status === 'PENDING' && String(payingBookingId) === String(booking.id) && (
                  <PaymentProviderOptions
                    booking={booking}
                    onClose={() => setPayingBookingId(null)}
                    navigateToPayment={navigateToPayment}
                  />
                )}
              </article>
            ))}
            {bookings.length === 0 && <p className="empty-state">Bạn chưa có đơn đặt vé.</p>}
          </div>
        </section>
      )}

      {tab === 'tickets' && (
        <section className="panel">
          <div className="panel-heading"><div><p className="eyebrow">MÃ VÉ</p><h2>Vé của tôi</h2></div></div>
          <div className="record-list">
            {tickets.map((ticket) => (
              <article className="record-card" key={ticket.ticket_id}>
                <div>
                  <strong>{ticket.movie_title} · {ticket.seat_code}</strong>
                  <p>{ticket.ticket_code} · {ticket.cinema_name} · {formatDateTime(ticket.starts_at)}</p>
                  <p>Trạng thái: {ticket.ticket_status}</p>
                </div>
              </article>
            ))}
            {tickets.length === 0 && <p className="empty-state">Vé đã thanh toán sẽ xuất hiện tại đây.</p>}
          </div>
        </section>
      )}

      {tab === 'favorites' && (
        <section className="panel">
          <div className="panel-heading"><div><p className="eyebrow">DANH SÁCH CỦA BẠN</p><h2>Phim đã lưu</h2></div></div>
          <div className="movie-grid">
            {favorites.map((movie) => (
              <article className="movie-card" key={movie.id}>
                {movie.poster_url && <img className="movie-poster" src={movie.poster_url} alt={`Áp phích ${movie.title}`} />}
                <div className="movie-copy">
                  <span className="movie-status">{movie.status}</span>
                  <h3>{movie.title}</h3>
                  <p>{movie.genres || 'Chưa phân loại'} · {movie.duration_minutes} phút</p>
                  <div className="movie-actions">
                    <a className="secondary-button button-link" href={`/movies/${movie.id}`}>Xem chi tiết</a>
                    <button className="secondary-button" type="button" disabled={busy} onClick={() => toggleFavorite(movie)}>Bỏ lưu</button>
                  </div>
                </div>
              </article>
            ))}
            {favorites.length === 0 && <p className="empty-state">Bạn chưa lưu phim nào.</p>}
          </div>
        </section>
      )}
    </div>
  )
}
