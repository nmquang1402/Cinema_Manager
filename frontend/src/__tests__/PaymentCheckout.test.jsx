import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import PaymentCheckout from '../components/PaymentCheckout.jsx'
import { apiRequest } from '../lib/api.js'

vi.mock('../lib/api.js', async (importOriginal) => {
  const actual = await importOriginal()
  return { ...actual, apiRequest: vi.fn() }
})

vi.mock('qrcode', () => ({
  default: { toDataURL: vi.fn(async () => 'data:image/png;base64,generated') },
}))

describe('PaymentCheckout', () => {
  const booking = { id: 17, booking_code: 'LM-17', total_amount_vnd: 120000 }
  const navigateToPayment = vi.fn()

  beforeEach(() => {
    navigateToPayment.mockReset()
  })

  afterEach(cleanup)

  it('loads the selected payment without creating another transaction', async () => {
    apiRequest.mockResolvedValue({
      id: 93,
      booking_id: 17,
      provider: 'ZALOPAY',
      status: 'PENDING',
      qr_payload: '000201010212-PAYMENT-QR',
      checkout_url: 'https://pay.example/order/93',
    })

    render(<PaymentCheckout booking={booking} paymentId={93} />)

    expect(await screen.findByRole('img', { name: 'Mã QR thanh toán ZaloPay' }))
      .toHaveAttribute('src', 'data:image/png;base64,generated')
    expect(screen.getByRole('link', { name: 'Mở ứng dụng ZaloPay' }))
      .toHaveAttribute('href', 'https://pay.example/order/93')
    expect(apiRequest).toHaveBeenCalledWith('/api/customer/payments/93')
    expect(apiRequest).not.toHaveBeenCalledWith(
      '/api/customer/bookings/17/payments',
      expect.anything(),
    )
  })

  it('retries a failed payment with the chosen provider and replaces the payment route ID', async () => {
    apiRequest.mockImplementation(async (path) => {
      if (path === '/api/customer/payments/93') {
        return { id: 93, booking_id: 17, provider: 'ZALOPAY', status: 'FAILED' }
      }
      if (path === '/api/customer/bookings/17/payments') return { id: 94 }
      throw new Error(`Unexpected API request: ${path}`)
    })

    render(
      <PaymentCheckout
        booking={booking}
        paymentId={93}
        navigateToPayment={navigateToPayment}
      />,
    )

    fireEvent.click(await screen.findByRole('button', { name: 'Thử lại với ZaloPay' }))

    await waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith('/api/customer/bookings/17/payments', {
        method: 'POST',
        body: JSON.stringify({ provider: 'ZALOPAY' }),
      })
    })
    expect(navigateToPayment).toHaveBeenCalledWith('/customer/payment?bookingId=17&paymentId=94')
  })

  it('shows the SePay VietQR image and transfer content without a checkout link', async () => {
    apiRequest.mockResolvedValue({
      id: 95,
      booking_id: 17,
      provider: 'SEPAY',
      status: 'PENDING',
      provider_transaction_code: 'SP17ABCDEF123',
      qr_payload: '',
      qr_image_url: 'https://vietqr.app/img?acc=1017588888&bank=Vietcombank&amount=120000&des=SP17ABCDEF123&template=compact',
      checkout_url: '',
    })

    render(<PaymentCheckout booking={booking} paymentId={95} />)

    expect(await screen.findByRole('img', { name: 'Mã QR thanh toán SePay' }))
      .toHaveAttribute('src', expect.stringContaining('vietqr.app/img'))
    expect(screen.getByText('SP17ABCDEF123')).toBeInTheDocument()
    expect(screen.queryByRole('link')).not.toBeInTheDocument()
  })

  it('shows a success popup after payment and navigates to tickets on confirm', async () => {
    apiRequest.mockResolvedValue({
      id: 96,
      booking_id: 17,
      provider: 'ZALOPAY',
      status: 'SUCCESS',
      qr_payload: '000201010212-PAYMENT-QR',
    })
    const navigateToTickets = vi.fn()

    render(
      <PaymentCheckout
        booking={booking}
        paymentId={96}
        navigateToTickets={navigateToTickets}
      />,
    )

    const dialog = await screen.findByRole('dialog', { name: 'Thanh toán thành công' })
    expect(dialog).toBeInTheDocument()
    expect(screen.queryByText('Thanh toán thành công. Vé đã được phát hành.')).not.toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Xác nhận' }))
    expect(navigateToTickets).toHaveBeenCalledTimes(1)
  })

  it('shows an explicit error when the payment belongs to a different booking', async () => {
    apiRequest.mockResolvedValue({
      id: 93,
      booking_id: 18,
      provider: 'ZALOPAY',
      status: 'PENDING',
      qr_payload: '000201010212-PAYMENT-QR',
    })

    render(<PaymentCheckout booking={booking} paymentId={93} />)

    expect(await screen.findByRole('alert')).toHaveTextContent(/không thuộc đơn đặt vé/i)
  })
})
