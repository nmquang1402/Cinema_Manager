import { useEffect, useState } from 'react'
import { apiRequest, errorMessage, formatDateTime, formatMoney } from '../lib/api.js'
import ChatWidget from '../components/ChatWidget.jsx'
import PaymentProviderOptions from '../components/PaymentProviderOptions.jsx'

function ticketStatusLabel(status) {
  if (status === 'BOOKED') return 'Chưa check-in'
  if (status === 'CHECKED_IN') return 'Đã check-in'
  if (status === 'CANCELLED') return 'Đã hủy'
  return status
}

function SectionMessage({ error, message }) {
  return (
    <>
      {error && <p className="form-message error-message" role="alert">{error}</p>}
      {message && <p className="form-message success-message" role="status">{message}</p>}
    </>
  )
}

const tabs = [
  ['bookings', 'Đơn đặt vé'],
  ['tickets', 'Vé của tôi'],
  ['favorites', 'Phim đã lưu'],
]

export default function CustomerWorkspace({
  initialTab = 'bookings',
  navigateToPayment,
}) {
  const requestedTab = new URLSearchParams(window.location.search).get('tab')
  const startingTab = tabs.some(([value]) => value === requestedTab)
    ? requestedTab
    : tabs.some(([value]) => value === initialTab)
      ? initialTab
      : 'bookings'
  const [tab, setTab] = useState(startingTab)
  const [bookings, setBookings] = useState([])
  const [tickets, setTickets] = useState([])
  const [favorites, setFavorites] = useState([])
  const [payingBookingId, setPayingBookingId] = useState(null)
  const [selectedTicket, setSelectedTicket] = useState(null)
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [busy, setBusy] = useState(false)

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
    loadAccountData().catch((requestError) => setError(errorMessage(requestError)))
  }, [])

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

  return (
    <div className="workspace-content">
      <nav className="workspace-tabs menu-bar" aria-label="Chức năng khách hàng">
        {tabs.map(([value, label]) => (
          <button className={tab === value ? 'active' : ''} key={value} onClick={() => setTab(value)} type="button">
            {label}
          </button>
        ))}
      </nav>
      <SectionMessage error={error} message={message} />

      {tab === 'bookings' && (
        <section className="panel">
          <div className="panel-heading"><div><h2>Đơn đặt vé</h2><p>Thanh toán vé đã đặt của bạn</p></div></div>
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
          <div className="panel-heading"><div><h2>Vé của tôi</h2><p>Thông tin vé đã mua</p></div></div>
          <div className="record-list">
            {tickets.map((ticket) => (
              <article className="record-card ticket-card" key={ticket.ticket_id}>
                <div>
                  <strong className="ticket-movie-title">{ticket.movie_title}</strong>
                  <p>{ticket.seat_code} · <code>{ticket.ticket_code}</code></p>
                </div>
                <button
                  className="secondary-button"
                  type="button"
                  onClick={() => setSelectedTicket(ticket)}
                >
                  Xem chi tiết
                </button>
              </article>
            ))}
            {tickets.length === 0 && <p className="empty-state">Vé đã thanh toán sẽ xuất hiện tại đây.</p>}
          </div>
        </section>
      )}

      {tab === 'favorites' && (
        <section className="panel">
          <div className="panel-heading"><div><h2>Phim đã lưu</h2><p>Các bộ phim yêu thích của bạn</p></div></div>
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
      {selectedTicket && (
        <div className="modal-backdrop">
          <div
            className="modal-dialog ticket-detail-dialog"
            role="dialog"
            aria-modal="true"
            aria-label={`Chi tiết vé ${selectedTicket.ticket_code}`}
          >
            <h2>{selectedTicket.movie_title}</h2>
            <div className="ticket-detail-info">
              <p><span>Ghế</span><strong>{selectedTicket.seat_code}</strong></p>
              <p><span>Mã vé</span><strong>{selectedTicket.ticket_code}</strong></p>
              <p><span>Rạp</span><strong>{selectedTicket.cinema_name}</strong></p>
              <p><span>Phòng</span><strong>{selectedTicket.auditorium_name}</strong></p>
              <p><span>Suất chiếu</span><strong>{formatDateTime(selectedTicket.starts_at)}</strong></p>
              <p><span>Trạng thái</span><strong>{ticketStatusLabel(selectedTicket.ticket_status)}</strong></p>
            </div>
            <p className="helper-text">Đọc số điện thoại hoặc mã vé cho nhân viên để check-in khi vào rạp.</p>
            <button className="submit-button" type="button" onClick={() => setSelectedTicket(null)}>Đóng</button>
          </div>
        </div>
      )}
      <ChatWidget onBookingCreated={loadAccountData} />
    </div>
  )
}
