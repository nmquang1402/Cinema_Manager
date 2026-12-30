import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import CustomerWorkspace from '../workspaces/CustomerWorkspace.jsx'
import { apiRequest } from '../lib/api.js'

vi.mock('../lib/api.js', async (importOriginal) => {
  const actual = await importOriginal()
  return { ...actual, apiRequest: vi.fn() }
})

describe('CustomerWorkspace payment selection', () => {
  const navigate = vi.fn()
  const movie = {
    id: 17,
    title: 'Phim đã lưu thử',
    status: 'NOW_SHOWING',
    duration_minutes: 120,
    synopsis: 'Mô tả phim',
  }

  beforeEach(() => {
    navigate.mockReset()
    apiRequest.mockImplementation(async (path) => {
      if (path === '/api/customer/movies') return []
      if (path === '/api/customer/bookings') {
        return [{
          id: 17,
          booking_code: 'LM-17',
          movie_title: 'Phim kiểm thử',
          status: 'PENDING',
          total_amount_vnd: 120000,
        }]
      }
      if (path === '/api/customer/tickets' || path === '/api/customer/movies/favorites') return []
      if (path === '/api/customer/bookings/17/payments') return { id: 93 }
      if (path.startsWith('/api/customer/showtimes?')) return []
      throw new Error(`Unexpected API request: ${path}`)
    })
  })

  afterEach(cleanup)

  it('creates only the selected provider payment and navigates to its same-tab QR route', async () => {
    render(
      <CustomerWorkspace
        initialTab="bookings"
        showBooking={false}
        navigateToPayment={navigate}
      />,
    )

    await screen.findByText('Phim kiểm thử')
    fireEvent.click(screen.getByRole('button', { name: 'Thanh toán' }))

    expect(screen.queryByRole('img', { name: /mã qr/i })).not.toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'MoMo' }))
    expect(await screen.findByRole('alert'))
      .toHaveTextContent('Chức năng MoMo đang bảo trì. Vui lòng chọn phương thức thanh toán khác.')
    expect(apiRequest).not.toHaveBeenCalledWith('/api/customer/bookings/17/payments', expect.anything())
    expect(navigate).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole('button', { name: 'ZaloPay' }))

    await waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith('/api/customer/bookings/17/payments', {
        method: 'POST',
        body: JSON.stringify({ provider: 'ZALOPAY' }),
      })
    })
    expect(navigate).toHaveBeenCalledWith('/customer/payment?bookingId=17&paymentId=93')
    expect(screen.queryByRole('img', { name: /mã qr/i })).not.toBeInTheDocument()
  })

  it('loads saved movies and removes a favorite from the saved list', async () => {
    apiRequest.mockImplementation(async (path) => {
      if (path === '/api/customer/movies') return []
      if (path === '/api/customer/bookings' || path === '/api/customer/tickets') return []
      if (path === '/api/customer/movies/favorites') return [movie]
      if (path === '/api/customer/showtimes?movieId=17') return []
      if (path === '/api/customer/movies/17/favorite') return null
      throw new Error(`Unexpected API request: ${path}`)
    })

    render(<CustomerWorkspace initialTab="favorites" />)

    expect(await screen.findByText('Phim đã lưu thử')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Bỏ lưu' }))

    await waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith('/api/customer/movies/17/favorite', { method: 'DELETE' })
    })
    expect(screen.queryByText('Phim đã lưu thử')).not.toBeInTheDocument()
    expect(apiRequest).not.toHaveBeenCalledWith('/api/customer/movies/recommendations')
    expect(apiRequest).not.toHaveBeenCalledWith('/api/customer/ticket-passes')
  })

  it('does not render the old booking tab in the customer account', async () => {
    render(<CustomerWorkspace />)

    await screen.findByText('Phim kiểm thử')
    expect(screen.queryByRole('button', { name: 'Đặt vé' })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Đơn đặt vé' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Vé của tôi' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Phim đã lưu' })).toBeInTheDocument()
  })

  it('opens the tickets tab from the tab query parameter and shows movie title, seat and ticket code', async () => {
    window.history.replaceState({}, '', '/customer?tab=tickets')
    apiRequest.mockImplementation(async (path) => {
      if (path === '/api/customer/bookings') return []
      if (path === '/api/customer/tickets') {
        return [{
          ticket_id: 1,
          ticket_code: 'TK-ABC123',
          movie_title: 'Phim kiểm thử',
          seat_code: 'A1',
          cinema_name: 'Rạp 1',
          ticket_status: 'BOOKED',
        }]
      }
      if (path === '/api/customer/movies/favorites') return []
      throw new Error(`Unexpected API request: ${path}`)
    })

    render(<CustomerWorkspace />)

    expect(await screen.findByText('Phim kiểm thử')).toBeInTheDocument()
    expect(screen.getByText(/A1/)).toBeInTheDocument()
    expect(screen.getByText('TK-ABC123')).toBeInTheDocument()
    expect(screen.queryByText(/Rạp 1/)).not.toBeInTheDocument()
    expect(screen.queryByText(/BOOKED/)).not.toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'Xem chi tiết' }))
    const dialog = await screen.findByRole('dialog', { name: 'Chi tiết vé TK-ABC123' })
    expect(within(dialog).getByText('Phim kiểm thử')).toBeInTheDocument()
    expect(within(dialog).getByText('Rạp 1')).toBeInTheDocument()
    expect(within(dialog).getByText('Chưa check-in')).toBeInTheDocument()
    expect(within(dialog).queryByRole('img', { name: /Mã QR/ })).not.toBeInTheDocument()
    expect(within(dialog).getByText('Đọc số điện thoại hoặc mã vé cho nhân viên để check-in khi vào rạp.'))
      .toBeInTheDocument()

    fireEvent.click(within(dialog).getByRole('button', { name: 'Đóng' }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    window.history.replaceState({}, '', '/')
  })
})
