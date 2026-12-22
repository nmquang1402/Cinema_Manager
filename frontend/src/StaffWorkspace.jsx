import { useEffect, useState } from 'react'
import QRCode from 'qrcode'
import { apiRequest, errorMessage, formatDateTime, formatMoney } from './api.js'
import { buildSeatPositions } from './seatMap.js'
import { getPaymentPresentation } from './paymentPresentation.js'

function todayInVietnam() {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Ho_Chi_Minh',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(new Date())
  const values = Object.fromEntries(parts.map(({ type, value }) => [type, value]))
  return `${values.year}-${values.month}-${values.day}`
}

export default function StaffWorkspace() {
  const [tab, setTab] = useState('checkin')
  const [query, setQuery] = useState('')
  const [cinemas, setCinemas] = useState([])
  const [cinemaId, setCinemaId] = useState('')
  const [cinemaLoading, setCinemaLoading] = useState(true)
  const [tickets, setTickets] = useState([])
  const [shift, setShift] = useState(null)
  const [showtimeDate, setShowtimeDate] = useState(todayInVietnam)
  const [showtimes, setShowtimes] = useState([])
  const [showtimeId, setShowtimeId] = useState('')
  const [seatMap, setSeatMap] = useState(null)
  const [selectedSeatIds, setSelectedSeatIds] = useState([])
  const [buyerName, setBuyerName] = useState('')
  const [buyerPhone, setBuyerPhone] = useState('')
  const [sale, setSale] = useState(null)
  const [payment, setPayment] = useState(null)
  const [qrDataUrl, setQrDataUrl] = useState('')
  const [saleTickets, setSaleTickets] = useState([])
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [busy, setBusy] = useState(false)
  const seatPositions = buildSeatPositions(seatMap)
  const paymentPresentation = getPaymentPresentation(payment || {})

  useEffect(() => {
    apiRequest('/api/staff/cinemas')
      .then((items) => {
        setCinemas(items)
        if (items.length) setCinemaId(String(items[0].id))
      })
      .catch((requestError) => setError(errorMessage(requestError)))
      .finally(() => setCinemaLoading(false))
    apiRequest('/api/staff/shifts/current')
      .then((current) => {
        if (current?.status === 'IN_PROGRESS') setShift(current)
      })
      .catch((requestError) => setError(errorMessage(requestError)))
  }, [])

  useEffect(() => {
    if (shift?.status !== 'IN_PROGRESS') {
      setShowtimes([])
      return
    }
    const params = new URLSearchParams({ date: showtimeDate })
    apiRequest(`/api/customer/showtimes?${params}`)
      .then((items) => {
        setShowtimes(items.filter((item) => String(item.cinema_id) === String(shift.cinema_id)))
        setShowtimeId('')
        setSeatMap(null)
        setSelectedSeatIds([])
      })
      .catch((requestError) => setError(errorMessage(requestError)))
  }, [shift?.cinema_id, shift?.status, showtimeDate])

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

  useEffect(() => {
    if (!sale || payment?.status !== 'PENDING') return undefined
    let active = true
    const timer = window.setInterval(async () => {
      try {
        const status = await apiRequest(
          `/api/staff/sales/${sale.bookingId}/payments/${payment.id}`,
        )
        if (!active) return
        setPayment((current) => ({ ...current, ...status }))
        if (status.status === 'SUCCESS') {
          setSale((current) => ({ ...current, status: 'BOOKED' }))
          const params = new URLSearchParams({ query: sale.bookingCode })
          const issuedTickets = await apiRequest(`/api/staff/tickets/search?${params}`)
          if (active) setSaleTickets(issuedTickets)
        }
      } catch (requestError) {
        if (active) setError(errorMessage(requestError))
      }
    }, 2500)
    return () => {
      active = false
      window.clearInterval(timer)
    }
  }, [sale?.bookingId, sale?.bookingCode, payment?.id, payment?.status])

  useEffect(() => {
    let active = true
    setQrDataUrl('')
    if (paymentPresentation.qrImageUrl) {
      setQrDataUrl(paymentPresentation.qrImageUrl)
      return () => {
        active = false
      }
    }
    if (!paymentPresentation.qrPayload) return undefined
    QRCode.toDataURL(paymentPresentation.qrPayload, { width: 240, margin: 2 })
      .then((dataUrl) => {
        if (active) setQrDataUrl(dataUrl)
      })
      .catch(() => {
        if (active) setError('Không thể tạo mã QR. Hãy dùng liên kết thanh toán bên dưới.')
      })
    return () => {
      active = false
    }
  }, [paymentPresentation.qrImageUrl, paymentPresentation.qrPayload])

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
      setTickets([])
      setQuery('')
      setMessage('Đã kết thúc ca làm.')
    })
  }

  function toggleSeat(seat) {
    const seatId = Number(seat.seat_id)
    if (selectedSeatIds.includes(seatId)) {
      setSelectedSeatIds((current) => current.filter((id) => id !== seatId))
      setError('')
      return
    }
    if (selectedSeatIds.length >= 10) {
      setError('Mỗi đơn chỉ được bán tối đa 10 ghế.')
      return
    }
    setError('')
    setSelectedSeatIds((current) => [...current, seatId])
  }

  function createSale(event) {
    event.preventDefault()
    if (!selectedSeatIds.length || !showtimeId) {
      setError('Vui lòng chọn suất chiếu và ít nhất một ghế.')
      return
    }
    action(async () => {
      const result = await apiRequest('/api/staff/sales', {
        method: 'POST',
        body: JSON.stringify({
          showtimeId: Number(showtimeId),
          seatIds: selectedSeatIds,
          buyerName: buyerName.trim(),
          buyerPhone: buyerPhone.trim(),
        }),
      })
      setSale(result)
      setPayment(null)
      setSaleTickets([])
      setSelectedSeatIds([])
      setSeatMap(await apiRequest(`/api/customer/showtimes/${showtimeId}/seats`))
      setMessage(`Đã giữ ghế cho đơn ${result.bookingCode}. Chọn phương thức thanh toán.`)
    })
  }

  function createPayment(provider) {
    action(async () => {
      const result = await apiRequest(`/api/staff/sales/${sale.bookingId}/payments`, {
        method: 'POST',
        body: JSON.stringify({ provider }),
      })
      setPayment(result)
    })
  }

  function confirmCash() {
    action(async () => {
      const result = await apiRequest(
        `/api/staff/sales/${sale.bookingId}/cash-confirmation`,
        { method: 'POST' },
      )
      setSale(result)
      setSaleTickets(result.tickets || [])
      setPayment(null)
      setMessage('Đã xác nhận nhận tiền mặt và phát hành vé.')
    })
  }

  function resetSale() {
    setSale(null)
    setPayment(null)
    setSaleTickets([])
    setBuyerName('')
    setBuyerPhone('')
    setShowtimeId('')
    setSeatMap(null)
    setSelectedSeatIds([])
  }

  return (
    <div className="workspace-content">
      <nav className="workspace-tabs menu-bar" aria-label="Chức năng nhân viên">
        {[
          ['checkin', 'Tra cứu & check-in'],
          ['shift', 'Ca làm việc'],
          ['sale', 'Bán vé tại quầy'],
        ].map(([value, label]) => (
          <button className={tab === value ? 'active' : ''} key={value} onClick={() => setTab(value)} type="button">
            {label}
          </button>
        ))}
      </nav>
      {error && <p className="form-message error-message" role="alert">{error}</p>}
      {message && <p className="form-message success-message" role="status">{message}</p>}
      {tab === 'checkin' && (
        <section className="panel">
          <div className="panel-heading"><div><p className="eyebrow">VẬN HÀNH</p><h2>Tra cứu & check-in vé</h2></div></div>
          {shift?.status !== 'IN_PROGRESS' ? (
            <p className="empty-state">Bắt đầu ca làm để tra cứu và check-in vé.</p>
          ) : (
            <>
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
            </>
          )}
        </section>
      )}

      {tab === 'shift' && (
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
      )}

      {tab === 'sale' && (
        <section className="panel panel-wide">
          <div className="panel-heading"><div><p className="eyebrow">BÁN TẠI QUẦY</p><h2>Bán vé cho khách không có tài khoản</h2></div></div>
          {shift?.status !== 'IN_PROGRESS' ? (
            <p className="empty-state">Bắt đầu ca làm để bán vé tại quầy.</p>
          ) : sale ? (
            <div className="counter-sale-summary">
              <div>
                <strong>Đơn {sale.bookingCode}</strong>
                <p>{sale.buyerName || buyerName} · {sale.buyerPhone || buyerPhone}</p>
                <p>{formatMoney(sale.totalAmountVnd)} · {sale.status === 'BOOKED' ? 'Đã thanh toán' : 'Đang chờ thanh toán'}</p>
              </div>
              {sale.status === 'PENDING' && (!payment || payment.status === 'FAILED') && (
                <div className="counter-payment-options">
                  <p className="helper-text">Chọn phương thức sau khi xác nhận thông tin đơn.</p>
                  <div className="button-row">
                    <button className="secondary-button" type="button" disabled={busy} onClick={confirmCash}>Xác nhận đã nhận tiền mặt</button>
                    <button className="secondary-button" type="button" disabled={busy} onClick={() => createPayment('MOMO')}>Thanh toán MoMo</button>
                    <button className="secondary-button" type="button" disabled={busy} onClick={() => createPayment('ZALOPAY')}>Thanh toán ZaloPay</button>
                    <button className="secondary-button" type="button" disabled={busy} onClick={() => createPayment('SEPAY')}>Chuyển khoản QR (SePay)</button>
                  </div>
                </div>
              )}
              {payment && (
                <div className="counter-payment-status" aria-live="polite">
                  <strong>{payment.provider === 'MOMO' ? 'MoMo' : payment.provider === 'SEPAY' ? 'SePay' : 'ZaloPay'} · {payment.status}</strong>
                  {payment.status === 'PENDING' && (
                    <>
                      <p className="helper-text">Đang chờ nhà cung cấp xác nhận. Chưa phát hành vé.</p>
                      {qrDataUrl && <img className="counter-payment-qr" src={qrDataUrl} alt="Mã QR thanh toán" />}
                      {payment.provider === 'SEPAY' && payment.provider_transaction_code && (
                        <p className="helper-text">
                          Nội dung chuyển khoản: <strong>{payment.provider_transaction_code}</strong>
                        </p>
                      )}
                      {paymentPresentation.checkoutUrl && (
                        <a className="submit-button compact button-link" href={paymentPresentation.checkoutUrl} target="_blank" rel="noreferrer">
                          Mở trang thanh toán
                        </a>
                      )}
                    </>
                  )}
                  {payment.status !== 'PENDING' && payment.status !== 'SUCCESS' && (
                    <p className="form-message error-message">
                      {payment.status === 'CANCELLED'
                        ? 'Giao dịch đã bị hủy hoặc đơn đã hết hạn. Tạo đơn bán mới để tiếp tục.'
                        : 'Giao dịch chưa thành công. Có thể chọn phương thức khác.'}
                    </p>
                  )}
                </div>
              )}
              {sale.status === 'BOOKED' && saleTickets.length > 0 && (
                <div className="counter-issued-tickets">
                  <strong>Vé đã phát hành</strong>
                  {saleTickets.map((ticket) => (
                    <p key={ticket.ticket_id}>{ticket.seat_code} · <code>{ticket.ticket_code}</code></p>
                  ))}
                </div>
              )}
              {sale.status === 'BOOKED' && (
                <button className="secondary-button" type="button" onClick={resetSale}>Tạo đơn bán tiếp theo</button>
              )}
              {payment?.status === 'CANCELLED' && (
                <button className="secondary-button" type="button" onClick={resetSale}>Tạo đơn bán mới</button>
              )}
            </div>
          ) : (
            <>
              <div className="counter-sale-form-grid">
                <label className="field">
                  Ngày chiếu
                  <input type="date" min={todayInVietnam()} value={showtimeDate} onChange={(event) => setShowtimeDate(event.target.value)} />
                </label>
                <label className="field">
                  Tên khách hàng
                  <input value={buyerName} onChange={(event) => setBuyerName(event.target.value)} maxLength={100} required />
                </label>
                <label className="field">
                  Số điện thoại
                  <input value={buyerPhone} onChange={(event) => setBuyerPhone(event.target.value)} maxLength={20} required />
                </label>
              </div>
              <div className="showtime-list">
                {showtimes.map((item) => (
                  <button
                    type="button"
                    className={`showtime-option${String(item.id) === String(showtimeId) ? ' selected' : ''}`}
                    key={item.id}
                    onClick={() => {
                      setShowtimeId(String(item.id))
                      setSelectedSeatIds([])
                      setError('')
                    }}
                  >
                    <strong>{formatDateTime(item.starts_at)}</strong>
                    <span>{item.movie_title} · {item.auditorium_name}</span>
                    <small>Thường {formatMoney(item.regular_price_vnd)} · VIP {formatMoney(item.vip_price_vnd)}</small>
                  </button>
                ))}
                {showtimes.length === 0 && <p className="empty-state">Không có suất chiếu tại rạp đang mở ca vào ngày này.</p>}
              </div>
              {seatMap && (
                <div className="counter-seat-section">
                  <div className="seat-heading">
                    <div><p className="eyebrow">SƠ ĐỒ GHẾ</p><h3>{selectedSeatIds.length} ghế đang chọn</h3></div>
                  </div>
                  <p className="screen-label">MÀN HÌNH</p>
                  <div
                    className="seat-grid counter-seat-grid"
                    role="grid"
                    aria-label="Sơ đồ ghế bán tại quầy"
                    data-seat-rows={seatMap.seat_rows}
                    data-seat-columns={seatMap.seat_columns}
                    style={{ gridTemplateColumns: `repeat(${seatMap.seat_columns}, minmax(0, 1fr))` }}
                  >
                    {seatPositions.map(({ row, column, seat }) => (
                      seat ? (
                        <button
                          key={seat.seat_id}
                          className={`seat ${seat.status.toLowerCase()} ${seat.seat_type.toLowerCase()}${selectedSeatIds.includes(Number(seat.seat_id)) ? ' selected' : ''}`}
                          type="button"
                          disabled={seat.status !== 'AVAILABLE' || busy}
                          aria-label={`${seat.seat_code}, ${seat.status}`}
                          title={`${seat.seat_code} · ${formatMoney(seat.price_vnd)}`}
                          onClick={() => toggleSeat(seat)}
                        >
                          {seat.seat_code}
                        </button>
                      ) : (
                        <span className="seat seat-empty" key={`empty-${row}-${column}`} aria-hidden="true" />
                      )
                    ))}
                  </div>
                  <div className="seat-legend">
                    <span><i className="seat-dot available" /> Trống</span>
                    <span><i className="seat-dot vip" /> VIP</span>
                    <span><i className="seat-dot booked" /> Đã đặt</span>
                    <span><i className="seat-dot selected" /> Đang chọn</span>
                  </div>
                  <p className="helper-text">Tổng tiền do máy chủ tính. Ghế được giữ tối đa 10 phút sau khi xác nhận.</p>
                </div>
              )}
              <button
                className="submit-button"
                type="button"
                disabled={busy || !showtimeId || selectedSeatIds.length === 0 || !buyerName.trim() || !buyerPhone.trim()}
                onClick={createSale}
              >
                {busy ? 'Đang xử lý…' : 'Xác nhận thanh toán'}
              </button>
            </>
          )}
        </section>
      )}
    </div>
  )
}
