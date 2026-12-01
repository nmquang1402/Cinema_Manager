import { useEffect, useState } from 'react'
import { apiRequest, errorMessage, formatDateTime } from './api.js'

export default function StaffWorkspace() {
  const [query, setQuery] = useState('')
  const [cinemas, setCinemas] = useState([])
  const [cinemaId, setCinemaId] = useState('')
  const [cinemaLoading, setCinemaLoading] = useState(true)
  const [tickets, setTickets] = useState([])
  const [shift, setShift] = useState(null)
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    apiRequest('/api/staff/cinemas')
      .then((items) => {
        setCinemas(items)
        if (items.length) setCinemaId(String(items[0].id))
      })
      .catch((requestError) => setError(errorMessage(requestError)))
      .finally(() => setCinemaLoading(false))
  }, [])

  async function action(callback) {
    setError('')
    setMessage('')
    setBusy(true)
    try {
      await callback()
    } catch (requestError) {
      setError(errorMessage(requestError))
    } finally {
      setBusy(false)
    }
  }

  function search(event) {
    event.preventDefault()
    action(async () => {
      const params = new URLSearchParams({ query: query.trim() })
      setTickets(await apiRequest(`/api/staff/tickets/search?${params}`))
    })
  }

  function checkIn(ticketCode) {
    action(async () => {
      await apiRequest('/api/staff/check-ins', {
        method: 'POST',
        body: JSON.stringify({ ticketCode }),
      })
      setMessage(`Đã check-in vé ${ticketCode}.`)
      const params = new URLSearchParams({ query: query.trim() })
      setTickets(await apiRequest(`/api/staff/tickets/search?${params}`))
    })
  }

  function startShift(event) {
    event.preventDefault()
    if (!cinemaId) return
    action(async () => {
      const result = await apiRequest('/api/staff/shifts/start', {
        method: 'POST',
        body: JSON.stringify({ cinemaId: Number(cinemaId) }),
      })
      setShift(result)
      setMessage('Đã bắt đầu ca làm.')
    })
  }

  function endShift() {
    action(async () => {
      const result = await apiRequest('/api/staff/shifts/end', { method: 'POST' })
      setShift(result)
      setMessage('Đã kết thúc ca làm.')
    })
  }

  return (
    <div className="workspace-content">
      {error && <p className="form-message error-message" role="alert">{error}</p>}
      {message && <p className="form-message success-message" role="status">{message}</p>}
      <div className="workspace-columns">
        <section className="panel">
          <div className="panel-heading"><div><p className="eyebrow">VẬN HÀNH</p><h2>Tra cứu & check-in vé</h2></div></div>
          <form className="inline-form" onSubmit={search}>
            <label className="field">
              Mã vé, mã đặt chỗ hoặc số điện thoại
              <input value={query} onChange={(event) => setQuery(event.target.value)} required />
            </label>
            <button className="submit-button compact" type="submit" disabled={busy}>Tra cứu</button>
          </form>
          <div className="record-list">
            {tickets.map((ticket) => (
              <article className="record-card" key={ticket.ticket_id}>
                <div>
                  <strong>{ticket.movie_title} · {ticket.seat_code}</strong>
                  <p>{ticket.ticket_code} · Đơn {ticket.booking_code}</p>
                  <p>{ticket.owner_name} · {ticket.owner_phone} · {formatDateTime(ticket.starts_at)}</p>
                  <p>{ticket.cinema_name} · {ticket.auditorium_name} · {ticket.ticket_status}</p>
                </div>
                {ticket.ticket_status === 'BOOKED' && (
                  <button className="submit-button compact" type="button" disabled={busy} onClick={() => checkIn(ticket.ticket_code)}>Check-in</button>
                )}
              </article>
            ))}
            {tickets.length === 0 && <p className="empty-state">Nhập mã vé, mã đặt chỗ hoặc số điện thoại để bắt đầu tra cứu.</p>}
          </div>
        </section>

        <section className="panel">
          <div className="panel-heading"><div><p className="eyebrow">CA LÀM VIỆC</p><h2>{shift?.status === 'IN_PROGRESS' ? 'Ca đang mở' : 'Chấm công'}</h2></div></div>
          {shift?.status === 'IN_PROGRESS' ? (
            <>
              <p className="helper-text">Bắt đầu: {formatDateTime(shift.started_at)} · Mã ca #{shift.id}</p>
              <button className="submit-button" type="button" disabled={busy} onClick={endShift}>Kết thúc ca</button>
            </>
          ) : (
            <form className="stack-form" onSubmit={startShift}>
              <label className="field">
                Chọn rạp
                <select value={cinemaId} onChange={(event) => setCinemaId(event.target.value)} disabled={cinemaLoading || cinemas.length === 0} required>
                  <option value="">{cinemaLoading ? 'Đang tải danh sách rạp…' : 'Chọn rạp đang hoạt động'}</option>
                  {cinemas.map((cinema) => <option key={cinema.id} value={cinema.id}>{cinema.name}</option>)}
                </select>
              </label>
              <p className="helper-text">Chọn rạp đang hoạt động nơi bạn bắt đầu ca làm.</p>
              <button className="submit-button" type="submit" disabled={busy || cinemaLoading || !cinemaId}>Bắt đầu ca</button>
            </form>
          )}
        </section>
      </div>
    </div>
  )
}
