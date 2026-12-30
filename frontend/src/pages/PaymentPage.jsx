import { useEffect, useState } from 'react'
import Header from '../components/Header.jsx'
import PaymentCheckout from '../components/PaymentCheckout.jsx'
import SiteFooter from '../components/SiteFooter.jsx'
import { apiRequest, errorMessage } from '../lib/api.js'

export default function CustomerPaymentPage({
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
