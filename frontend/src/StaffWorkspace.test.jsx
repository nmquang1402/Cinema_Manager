import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { afterEach, describe, expect, it, vi } from 'vitest'
import StaffWorkspace from './StaffWorkspace.jsx'
import { apiRequest } from './api.js'

vi.mock('./api.js', async (importOriginal) => {
  const actual = await importOriginal()
  return { ...actual, apiRequest: vi.fn() }
})

vi.mock('qrcode', () => ({
  default: { toDataURL: vi.fn(async () => 'data:image/png;base64,generated') },
}))

const seat = {
  showtime_seat_id: 1,
  seat_id: 1,
  seat_row: 'A',
  seat_number: 1,
  seat_code: 'A1',
  seat_type: 'REGULAR',
  status: 'AVAILABLE',
  price_vnd: 100000,
}

function mockApi({ pollStatus, seats = [seat] }) {
  apiRequest.mockImplementation(async (path, options = {}) => {
    if (path === '/api/staff/cinemas') return [{ id: 1, name: 'Rạp thử' }]
    if (path === '/api/staff/shifts/start' && options.method === 'POST') {
      return { id: 5, cinema_id: 1, status: 'IN_PROGRESS', started_at: '2026-12-17T09:00:00' }
    }
    if (path.startsWith('/api/customer/showtimes?')) {
      return [{
        id: 501,
        cinema_id: 1,
        starts_at: '2026-12-17T19:00:00',
        movie_title: 'Phim thử',
        auditorium_name: 'Phòng 1',
        regular_price_vnd: 100000,
        vip_price_vnd: 150000,
      }]
    }
    if (path === '/api/customer/showtimes/501/seats') {
      return { seat_rows: 1, seat_columns: seats.length, seats }
    }
    if (path === '/api/staff/sales' && options.method === 'POST') {
      return {
        bookingId: 17,
        bookingCode: 'LM-17',
        status: 'PENDING',
        totalAmountVnd: 100000,
        buyerName: 'Khách',
        buyerPhone: '0900000000',
      }
    }
    if (path === '/api/staff/sales/17/payments' && options.method === 'POST') {
      return {
        id: 93,
        provider: 'MOMO',
        status: 'PENDING',
        qr_payload: 'QR-PAYLOAD',
        checkout_url: 'https://pay.example/93',
      }
    }
    if (path === '/api/staff/sales/17/payments/93') {
      return {
        id: 93,
        provider: 'MOMO',
        status: pollStatus,
        qr_payload: 'QR-PAYLOAD',
        checkout_url: 'https://pay.example/93',
      }
    }
    throw new Error(`Unexpected API request: ${path}`)
  })
}

async function openCounterSale() {
  render(<StaffWorkspace />)
  await waitFor(() => expect(screen.getByRole('button', { name: 'Bắt đầu ca' })).toBeEnabled())
  fireEvent.click(screen.getByRole('button', { name: 'Bắt đầu ca' }))
  fireEvent.click(await screen.findByRole('button', { name: /Phim thử/ }))
  await screen.findByRole('grid', { name: 'Sơ đồ ghế bán tại quầy' })
  fireEvent.change(screen.getByLabelText('Tên khách hàng'), { target: { value: 'Khách' } })
  fireEvent.change(screen.getByLabelText('Số điện thoại'), { target: { value: '0900000000' } })
}

async function startQrPayment() {
  await openCounterSale()
  fireEvent.click(screen.getByRole('button', { name: 'A1, AVAILABLE' }))
  fireEvent.click(screen.getByRole('button', { name: 'Xác nhận thanh toán' }))
  await screen.findByText('Đơn LM-17')
  fireEvent.click(screen.getByRole('button', { name: 'Thanh toán MoMo' }))
}

describe('StaffWorkspace counter payments', () => {
  afterEach(cleanup)

  it('shows payment options again after a QR payment fails', async () => {
    mockApi({ pollStatus: 'FAILED' })
    await startQrPayment()

    expect(await screen.findByText(/Giao dịch chưa thành công/, {}, { timeout: 4000 }))
      .toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Xác nhận đã nhận tiền mặt' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Thanh toán ZaloPay' })).toBeInTheDocument()
  }, 10000)

  it('lets staff start a new sale after a QR payment is cancelled', async () => {
    mockApi({ pollStatus: 'CANCELLED' })
    await startQrPayment()

    expect(await screen.findByText(/Giao dịch đã bị hủy hoặc đơn đã hết hạn/, {}, { timeout: 4000 }))
      .toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Tạo đơn bán mới' }))
    expect(screen.getByLabelText('Tên khách hàng')).toHaveValue('')
    expect(screen.queryByText('Đơn LM-17')).not.toBeInTheDocument()
  }, 10000)

  it('limits each counter sale to ten selected seats', async () => {
    const seats = Array.from({ length: 11 }, (_, index) => ({
      ...seat,
      showtime_seat_id: index + 1,
      seat_id: index + 1,
      seat_number: index + 1,
      seat_code: `A${index + 1}`,
    }))
    mockApi({ pollStatus: 'PENDING', seats })
    await openCounterSale()

    for (let number = 1; number <= 11; number += 1) {
      fireEvent.click(screen.getByRole('button', { name: `A${number}, AVAILABLE` }))
    }

    expect(screen.getByText('Mỗi đơn chỉ được bán tối đa 10 ghế.')).toBeInTheDocument()
    expect(screen.getByText('10 ghế đang chọn')).toBeInTheDocument()
  })
})
