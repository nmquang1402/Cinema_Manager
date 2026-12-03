import { useEffect, useRef, useState } from 'react'
import { apiRequest, errorMessage, formatMoney } from './api.js'

const providers = [
  ['MOMO', 'MoMo'],
  ['ZALOPAY', 'ZaloPay'],
]

export default function PaymentCheckout({ booking, onPaid, onClose }) {
  const [payment, setPayment] = useState(null)
  const [busyProvider, setBusyProvider] = useState('')
  const [error, setError] = useState('')
  const [pollError, setPollError] = useState('')
  const onPaidRef = useRef(onPaid)

  useEffect(() => {
    onPaidRef.current = onPaid
  }, [onPaid])

  useEffect(() => {
    if (!payment || payment.status !== 'PENDING') return undefined
    let active = true
    let notified = false
    const timer = window.setInterval(async () => {
      try {
        const status = await apiRequest(`/api/customer/payments/${payment.id}`)
        if (!active) return
        setPayment((current) => ({ ...current, ...status }))
        setPollError('')
        if (status.status === 'SUCCESS' && !notified) {
          notified = true
          onPaidRef.current()
        }
      } catch (requestError) {
        if (active) setPollError(errorMessage(requestError))
      }
    }, 2500)
    return () => {
      active = false
      window.clearInterval(timer)
    }
  }, [payment?.id, payment?.status])

  async function startPayment(provider) {
    setBusyProvider(provider)
    setError('')
    setPollError('')
    try {
      const result = await apiRequest(`/api/customer/bookings/${booking.id}/payments`, {
        method: 'POST',
        body: JSON.stringify({ provider }),
      })
      setPayment(result)
    } catch (requestError) {
      setError(errorMessage(requestError))
    } finally {
      setBusyProvider('')
    }
  }

  const providerName = providers.find(([code]) => code === payment?.provider)?.[1] || payment?.provider
  const isMomo = payment?.provider === 'MOMO'
  const qrImageUrl = payment?.qr_image_url || (isMomo ? payment?.qr_code_url : '')
  const checkoutUrl = payment?.checkout_url || (!isMomo ? payment?.qr_code_url : '')

  return (
    <section className="payment-checkout" aria-label="Thanh toán đơn đặt vé">
      <div className="payment-checkout-heading">
        <div>
          <strong>Thanh toán đơn {booking.booking_code}</strong>
          <p>{formatMoney(booking.total_amount_vnd)} · Thời hạn giữ ghế 10 phút</p>
        </div>
        {onClose && <button className="link-button" type="button" onClick={onClose}>Đóng</button>}
      </div>
      {!payment && (
        <div className="payment-provider-options">
          <span>Chọn phương thức thanh toán sandbox:</span>
          {providers.map(([code, label]) => (
            <button
              className="secondary-button"
              key={code}
              type="button"
              disabled={Boolean(busyProvider)}
              onClick={() => startPayment(code)}
            >
              {busyProvider === code ? `Đang kết nối ${label}…` : label}
            </button>
          ))}
        </div>
      )}
      {error && <p className="form-message error-message" role="alert">{error}</p>}
      {payment && (
        <div className="payment-provider-content">
          <p className="helper-text">
            Thanh toán qua {providerName} sandbox · Trạng thái: {payment.status === 'SUCCESS'
              ? 'Đã thanh toán'
              : payment.status === 'PENDING'
                ? 'Đang chờ thanh toán'
                : payment.status}
          </p>
          {qrImageUrl && (
            <img className="payment-qr-image" src={qrImageUrl} alt={`Mã QR thanh toán ${providerName}`} />
          )}
          {checkoutUrl && (
            <a className="submit-button compact button-link" href={checkoutUrl} target="_blank" rel="noreferrer">
              {qrImageUrl ? `Mở ứng dụng ${providerName}` : `Mở trang ${providerName} để quét QR`}
            </a>
          )}
          {payment.status === 'PENDING' && <p className="helper-text">Trang sẽ tự cập nhật khi nhà cung cấp xác nhận giao dịch.</p>}
          {payment.status === 'SUCCESS' && <p className="form-message success-message" role="status">Thanh toán thành công. Vé đã được phát hành.</p>}
          {payment.status === 'FAILED' && <p className="form-message error-message" role="alert">Giao dịch thất bại. Bạn có thể thử lại.</p>}
          {payment.status === 'CANCELLED' && <p className="form-message error-message" role="alert">Giao dịch đã bị hủy hoặc đơn đã hết hạn.</p>}
          {pollError && <p className="form-message error-message" role="alert">Không kiểm tra được trạng thái: {pollError}</p>}
          {payment.status === 'FAILED' && (
            <div className="payment-provider-options">
              {providers.map(([code, label]) => (
                <button className="secondary-button" key={code} type="button" disabled={Boolean(busyProvider)} onClick={() => startPayment(code)}>
                  {busyProvider === code ? `Đang kết nối ${label}…` : `Thử lại với ${label}`}
                </button>
              ))}
            </div>
          )}
        </div>
      )}
    </section>
  )
}
