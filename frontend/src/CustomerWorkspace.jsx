import { useEffect, useMemo, useState } from 'react'
import { apiRequest, errorMessage, formatDateTime, formatMoney } from './api.js'
import PaymentCheckout from './PaymentCheckout.jsx'

const today = () => new Date().toLocaleDateString('en-CA', { timeZone: 'Asia/Ho_Chi_Minh' })

function SectionMessage({ error, message }) {
  return (
    <>
      {error && <p className="form-message error-message" role="alert">{error}</p>}
      {message && <p className="form-message success-message" role="status">{message}</p>}
    </>
  )
}

export default function CustomerWorkspace({ initialTab = 'booking', showBooking = true }) {
  const [tab, setTab] = useState(initialTab === 'booking' && !showBooking ? 'bookings' : initialTab)
  const [movies, setMovies] = useState([])
  const [showtimes, setShowtimes] = useState([])
  const [seats, setSeats] = useState([])
  const [bookings, setBookings] = useState([])
  const [tickets, setTickets] = useState([])
  const [passes, setPasses] = useState([])
  const [recommendations, setRecommendations] = useState([])
  const [movieId, setMovieId] = useState(new URLSearchParams(window.location.search).get('movieId') || '')
  const [showtimeId, setShowtimeId] = useState('')
  const [date, setDate] = useState(today())
  const [selectedSeatIds, setSelectedSeatIds] = useState([])
  const [payingBookingId, setPayingBookingId] = useState(null)
  const [passPrice, setPassPrice] = useState('100000')
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [busy, setBusy] = useState(false)

  const selectedMovie = useMemo(
    () => movies.find((movie) => String(movie.id) === String(movieId)),
    [movieId, movies],
  )
  const tabs = showBooking
    ? [
      ['booking', 'Đặt vé'],
      ['bookings', 'Đơn đặt vé'],
      ['tickets', 'Vé của tôi'],
      ['market', 'Chợ vé'],
      ['recommendations', 'Gợi ý phim'],
    ]
    : [
      ['bookings', 'Đơn đặt vé'],
      ['tickets', 'Vé của tôi'],
      ['market', 'Chợ vé'],
      ['recommendations', 'Gợi ý phim'],
    ]

  async function loadAccountData() {
    const [nextBookings, nextTickets, nextPasses, nextRecommendations] = await Promise.all([
      apiRequest('/api/customer/bookings'),
      apiRequest('/api/customer/tickets'),
      apiRequest('/api/customer/ticket-passes'),
      apiRequest('/api/customer/movies/recommendations'),
    ])
    setBookings(nextBookings)
    setTickets(nextTickets)
    setPasses(nextPasses)
    setRecommendations(nextRecommendations)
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
      setSeats([])
      return
    }
    const params = new URLSearchParams({ movieId, date })
    apiRequest(`/api/customer/showtimes?${params}`)
      .then((items) => {
        setShowtimes(items)
        setShowtimeId('')
        setSeats([])
        setSelectedSeatIds([])
      })
      .catch((requestError) => setError(errorMessage(requestError)))
  }, [movieId, date])

  useEffect(() => {
    if (!showtimeId) {
      setSeats([])
      setSelectedSeatIds([])
      return
    }
    apiRequest(`/api/customer/showtimes/${showtimeId}/seats`)
      .then(setSeats)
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
      await Promise.all([loadAccountData(), apiRequest(`/api/customer/showtimes/${showtimeId}/seats`).then(setSeats)])
    })
  }

  async function bookingPaymentSucceeded() {
    try {
      await loadAccountData()
      setMessage('Thanh toán sandbox thành công. Vé đã được phát hành.')
      setPayingBookingId(null)
    } catch (requestError) {
      setError(errorMessage(requestError))
    }
  }

  async function cancelBooking(bookingId) {
    await runAction(async () => {
      await apiRequest(`/api/customer/bookings/${bookingId}`, { method: 'DELETE' })
      await loadAccountData()
      setMessage('Đã hủy đơn đặt vé.')
    })
  }

  async function listTicket(ticketId) {
    await runAction(async () => {
      await apiRequest(`/api/customer/tickets/${ticketId}/pass`, {
        method: 'POST',
        body: JSON.stringify({ askingPriceVnd: Number(passPrice) }),
      })
      await loadAccountData()
      setMessage('Đã đăng bán vé trên chợ chuyển nhượng.')
    })
  }

  async function purchasePass(passId) {
    await runAction(async () => {
      const payment = await apiRequest(`/api/customer/ticket-passes/${passId}/purchase`, { method: 'POST' })
      await apiRequest(`/api/customer/payments/${payment.id}/simulate`, {
        method: 'POST',
        body: JSON.stringify({ success: true }),
      })
      await loadAccountData()
      setMessage('Mua vé chuyển nhượng thành công.')
    })
  }

  async function recordMovieView(id) {
    setMovieId(String(id))
    await runAction(() => apiRequest(`/api/customer/movies/${id}/view`, { method: 'POST' }))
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
              <select value={movieId} onChange={(event) => recordMovieView(event.target.value)}>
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
            {seats.length > 0 && (
              <>
                <div className="screen-label">MÀN HÌNH</div>
                <div className="seat-grid">
                  {seats.map((seat) => {
                    const selected = selectedSeatIds.includes(Number(seat.seat_id))
                    return (
                      <button
                        key={seat.seat_id}
                        type="button"
                        disabled={seat.status !== 'AVAILABLE'}
                        className={`seat ${seat.status.toLowerCase()} ${seat.seat_type.toLowerCase()}${selected ? ' selected' : ''}`}
                        title={`${seat.seat_code} · ${seat.status} · ${formatMoney(seat.price_vnd)}`}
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
                  <PaymentCheckout
                    booking={booking}
                    onPaid={bookingPaymentSucceeded}
                    onClose={() => setPayingBookingId(null)}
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
          <label className="field pass-price-field">
            Giá đăng bán (VND)
            <input type="number" min="1" value={passPrice} onChange={(event) => setPassPrice(event.target.value)} />
          </label>
          <div className="record-list">
            {tickets.map((ticket) => (
              <article className="record-card" key={ticket.ticket_id}>
                <div>
                  <strong>{ticket.movie_title} · {ticket.seat_code}</strong>
                  <p>{ticket.ticket_code} · {ticket.cinema_name} · {formatDateTime(ticket.starts_at)}</p>
                  <p>Trạng thái: {ticket.ticket_status}{ticket.pass_status ? ` · Pass: ${ticket.pass_status}` : ''}</p>
                </div>
                {ticket.ticket_status === 'BOOKED' && !ticket.pass_status && (
                  <button className="secondary-button" type="button" disabled={busy} onClick={() => listTicket(ticket.ticket_id)}>Đăng bán vé</button>
                )}
              </article>
            ))}
            {tickets.length === 0 && <p className="empty-state">Vé đã thanh toán sẽ xuất hiện tại đây.</p>}
          </div>
        </section>
      )}

      {tab === 'market' && (
        <section className="panel">
          <div className="panel-heading"><div><p className="eyebrow">CHUYỂN NHƯỢNG VÉ</p><h2>Vé đang mở bán</h2></div></div>
          <div className="record-list">
            {passes.map((pass) => (
              <article className="record-card" key={pass.id}>
                <div>
                  <strong>{pass.movie_title} · {pass.seat_code}</strong>
                  <p>{pass.cinema_name} · {pass.auditorium_name} · {formatDateTime(pass.starts_at)}</p>
                  <p>Người bán: {pass.seller_name} · {formatMoney(pass.asking_price_vnd)}</p>
                </div>
                <button className="submit-button compact" type="button" disabled={busy} onClick={() => purchasePass(pass.id)}>Mua & thanh toán demo</button>
              </article>
            ))}
            {passes.length === 0 && <p className="empty-state">Hiện chưa có vé nào được đăng bán.</p>}
          </div>
        </section>
      )}

      {tab === 'recommendations' && (
        <section className="panel">
          <div className="panel-heading"><div><p className="eyebrow">DÀNH CHO BẠN</p><h2>Gợi ý phim</h2></div></div>
          <div className="movie-grid">
            {recommendations.map((movie) => (
              <article className="movie-card" key={movie.id}>
                {movie.poster_url && <img className="movie-poster" src={movie.poster_url} alt={`Áp phích ${movie.title}`} />}
                <div className="movie-copy">
                  <span className="movie-status">{movie.status}</span>
                  <h3>{movie.title}</h3>
                  <p>{movie.genres || 'Gợi ý phổ biến'} · {movie.duration_minutes} phút</p>
                  <button className="secondary-button" type="button" onClick={() => { setTab('booking'); recordMovieView(movie.id) }}>Xem lịch chiếu</button>
                </div>
              </article>
            ))}
            {recommendations.length === 0 && <p className="empty-state">Chưa có gợi ý mới. Hãy xem hoặc đặt vé để cá nhân hóa gợi ý.</p>}
          </div>
        </section>
      )}
    </div>
  )
}
