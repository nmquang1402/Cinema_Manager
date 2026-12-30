import { useState } from 'react'
import { apiRequest, errorMessage } from '../lib/api.js'

const providers = [
  ['MOMO', 'MoMo'],
  ['ZALOPAY', 'ZaloPay'],
  ['SEPAY', 'Chuyển khoản QR (SePay)'],
]

export default function PaymentProviderOptions({
  booking,
  onClose,
  retry = false,
  navigateToPayment = (path) => window.location.assign(path),
}) {
  const [busyProvider, setBusyProvider] = useState('')
  const [error, setError] = useState('')

  async function startPayment(provider) {
    if (provider === 'MOMO') {
      setError('Chức năng MoMo đang bảo trì. Vui lòng chọn phương thức thanh toán khác.')
      return
    }
    setBusyProvider(provider)
    setError('')
    try {
      const payment = await apiRequest(`/api/customer/bookings/${booking.id}/payments`, {
        method: 'POST',
        body: JSON.stringify({ provider }),
      })
      if (!payment?.id) throw new Error('Nhà cung cấp không trả về mã giao dịch hợp lệ.')
      const query = new URLSearchParams({
        bookingId: String(booking.id),
        paymentId: String(payment.id),
      })
      navigateToPayment(`/customer/payment?${query}`)
    } catch (requestError) {
      setError(errorMessage(requestError))
    } finally {
      setBusyProvider('')
    }
  }

  return (
    <div className="payment-provider-options" aria-label="Chọn phương thức thanh toán">
      <span>Chọn phương thức thanh toán:</span>
      {providers.map(([code, label]) => (
        <button
          className="secondary-button"
          key={code}
          type="button"
          disabled={Boolean(busyProvider)}
          onClick={() => startPayment(code)}
        >
          {busyProvider === code
            ? `Đang kết nối ${label}…`
            : retry
              ? `Thử lại với ${label}`
              : label}
        </button>
      ))}
      {onClose && <button className="link-button" type="button" onClick={onClose}>Đóng</button>}
      {error && <p className="form-message error-message" role="alert">{error}</p>}
    </div>
  )
}
