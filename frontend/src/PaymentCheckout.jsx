import { useEffect, useRef, useState } from 'react'
import QRCode from 'qrcode'
import { apiRequest, errorMessage, formatMoney } from './api.js'
import { getPaymentPresentation } from './paymentPresentation.js'
import PaymentProviderOptions from './PaymentProviderOptions.jsx'

export default function PaymentCheckout({
  booking,
  paymentId,
  onPaid,
  navigateToPayment,
  navigateToTickets = () => window.location.assign('/customer?tab=tickets'),
}) {
  const [payment, setPayment] = useState(null)
  const [qrDataUrl, setQrDataUrl] = useState('')
  const [error, setError] = useState('')
  const [qrError, setQrError] = useState('')
  const [pollError, setPollError] = useState('')
  const [loading, setLoading] = useState(true)
  const onPaidRef = useRef(onPaid)
  const notifiedPaymentId = useRef(null)
  const presentation = getPaymentPresentation(payment || {})

  useEffect(() => {
    onPaidRef.current = onPaid
  }, [onPaid])

  useEffect(() => {
    let active = true
    setLoading(true)
    setError('')
    setPayment(null)
    apiRequest(`/api/customer/payments/${paymentId}`)
      .then((result) => {
        if (String(result.booking_id) !== String(booking.id)) {
          setError('Giao dịch không thuộc đơn đặt vé này.')
          return
        }
        if (!active) return
        setPayment(result)
        if (result.status === 'SUCCESS' && notifiedPaymentId.current !== result.id) {
          notifiedPaymentId.current = result.id
          onPaidRef.current?.()
        }
      })
      .catch((requestError) => {
        if (active) setError(errorMessage(requestError))
      })
      .finally(() => {
        if (active) setLoading(false)
      })
    return () => {
      active = false
    }
  }, [booking.id, paymentId])

  useEffect(() => {
    if (!payment || payment.status !== 'PENDING') return undefined
    let active = true
    const timer = window.setInterval(async () => {
      try {
        const status = await apiRequest(`/api/customer/payments/${payment.id}`)
        if (!active) return
        if (String(status.booking_id) !== String(booking.id)) {
          setError('Giao dịch không thuộc đơn đặt vé này.')
          return
        }
        setPayment((current) => ({ ...current, ...status }))
        setPollError('')
        if (status.status === 'SUCCESS' && notifiedPaymentId.current !== status.id) {
          notifiedPaymentId.current = status.id
          onPaidRef.current?.()
        }
      } catch (requestError) {
        if (active) setPollError(errorMessage(requestError))
      }
    }, 2500)
    return () => {
      active = false
      window.clearInterval(timer)
    }
  }, [booking.id, payment?.id, payment?.status])

  useEffect(() => {
    let active = true
    setQrDataUrl('')
    setQrError('')
    if (presentation.qrImageUrl) {
      setQrDataUrl(presentation.qrImageUrl)
      return () => {
        active = false
      }
    }
    if (!presentation.qrPayload) return undefined
    QRCode.toDataURL(presentation.qrPayload, { width: 260, margin: 2 })
      .then((dataUrl) => {
        if (active) setQrDataUrl(dataUrl)
      })
      .catch(() => {
        if (active) setQrError('Không thể tạo mã QR. Hãy dùng liên kết thanh toán bên dưới.')
      })
    return () => {
      active = false
    }
  }, [presentation.qrImageUrl, presentation.qrPayload])

  const providerName = payment?.provider === 'MOMO'
    ? 'MoMo'
    : payment?.provider === 'ZALOPAY'
      ? 'ZaloPay'
      : payment?.provider === 'SEPAY'
        ? 'SePay'
        : payment?.provider || 'nhà cung cấp'
  const hasQr = Boolean(presentation.qrImageUrl || presentation.qrPayload)
  const hasCheckout = Boolean(presentation.checkoutUrl)

  return (
    <section className="payment-checkout" aria-label="Thanh toán đơn đặt vé">
      <div className="payment-checkout-heading">
        <div>
          <strong>Thanh toán đơn {booking.booking_code}</strong>
          <p>{formatMoney(booking.total_amount_vnd)} · Thời hạn giữ ghế 10 phút</p>
        </div>
      </div>
      {loading && <p className="empty-state">Đang tải giao dịch thanh toán…</p>}
      {error && <p className="form-message error-message" role="alert">{error}</p>}
      {payment && !error && (
        <div className="payment-provider-content">
          <p className="helper-text">
            Thanh toán qua {providerName} sandbox · Trạng thái: {payment.status === 'SUCCESS'
              ? 'Đã thanh toán'
              : payment.status === 'PENDING'
                ? 'Đang chờ thanh toán'
                : payment.status}
          </p>
          {qrDataUrl && (
            <img className="payment-qr-image" src={qrDataUrl} alt={`Mã QR thanh toán ${providerName}`} />
          )}
          {payment.provider === 'SEPAY' && payment.provider_transaction_code && (
            <p className="helper-text">
              Nội dung chuyển khoản: <strong>{payment.provider_transaction_code}</strong>
            </p>
          )}
          {qrError && <p className="form-message error-message" role="alert">{qrError}</p>}
          {!hasQr && !hasCheckout && (
            <p className="form-message error-message" role="alert">
              Nhà cung cấp không trả về mã QR hoặc đường dẫn thanh toán hợp lệ.
            </p>
          )}
          {hasCheckout && (
            <a className="submit-button compact button-link" href={presentation.checkoutUrl} target="_blank" rel="noreferrer">
              {hasQr ? `Mở ứng dụng ${providerName}` : `Mở trang ${providerName} để thanh toán`}
            </a>
          )}
          {payment.status === 'PENDING' && <p className="helper-text">Trang sẽ tự cập nhật khi nhà cung cấp xác nhận giao dịch.</p>}
          {payment.status === 'FAILED' && <p className="form-message error-message" role="alert">Giao dịch thất bại. Bạn có thể thử lại.</p>}
          {payment.status === 'CANCELLED' && <p className="form-message error-message" role="alert">Giao dịch đã bị hủy hoặc đơn đã hết hạn.</p>}
          {pollError && <p className="form-message error-message" role="alert">Không kiểm tra được trạng thái: {pollError}</p>}
          {payment.status === 'FAILED' && (
            <PaymentProviderOptions
              booking={booking}
              retry
              navigateToPayment={navigateToPayment}
            />
          )}
        </div>
      )}
      {payment?.status === 'SUCCESS' && (
        <div className="modal-backdrop">
          <div className="modal-dialog" role="dialog" aria-modal="true" aria-label="Thanh toán thành công">
            <h2>Thanh toán thành công</h2>
            <p>Đơn đặt vé {booking.booking_code} đã được thanh toán. Vé đã được phát hành.</p>
            <button className="submit-button" type="button" onClick={navigateToTickets}>Xác nhận</button>
          </div>
        </div>
      )}
    </section>
  )
}
