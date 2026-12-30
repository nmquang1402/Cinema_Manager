import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from '../App.jsx'
import { apiRequest } from '../lib/api.js'

vi.mock('../lib/api.js', async (importOriginal) => {
  const actual = await importOriginal()
  return { ...actual, apiRequest: vi.fn() }
})

vi.mock('../workspaces/AdminWorkspace.jsx', () => ({ default: () => <div data-testid="admin-workspace" /> }))
vi.mock('../workspaces/CustomerWorkspace.jsx', () => ({ default: () => <div data-testid="customer-workspace" /> }))
vi.mock('../workspaces/StaffWorkspace.jsx', () => ({ default: () => <div data-testid="staff-workspace" /> }))

describe('customer payment route', () => {
  beforeEach(() => {
    apiRequest.mockReset()
    window.history.replaceState({}, '', '/customer/payment?bookingId=17&paymentId=93')
  })

  afterEach(() => {
    cleanup()
    window.history.replaceState({}, '', '/')
  })

  it('loads the customer booking and existing payment without creating a transaction', async () => {
    apiRequest.mockImplementation(async (path) => {
      if (path === '/api/customer/cinemas') return []
      if (path === '/api/auth/me') return { id: 7, roles: ['CUSTOMER'], fullName: 'Test Customer' }
      if (path === '/api/customer/movies') return []
      if (path === '/api/customer/bookings/17') {
        return { id: 17, booking_code: 'LM-17', total_amount_vnd: 120000 }
      }
      if (path === '/api/customer/payments/93') {
        return {
          id: 93,
          booking_id: 17,
          provider: 'ZALOPAY',
          status: 'PENDING',
          qr_payload: '000201010212-PAYMENT-QR',
        }
      }
      throw new Error(`Unexpected API request: ${path}`)
    })

    render(<App />)

    expect(await screen.findByText('Thanh toán đơn LM-17')).toBeInTheDocument()
    await waitFor(() => expect(apiRequest).toHaveBeenCalledWith('/api/customer/payments/93'))
    expect(apiRequest.mock.calls.some(([path]) => path === '/api/customer/bookings/17')).toBe(true)
    expect(apiRequest.mock.calls.some(([path]) => path.endsWith('/payments') && path.includes('/bookings/')))
      .toBe(false)
    expect(screen.getAllByRole('contentinfo')).toHaveLength(1)
    expect(screen.queryByLabelText('Chọn rạp phim')).not.toBeInTheDocument()
    expect(screen.queryByLabelText('Chọn trạng thái phim')).not.toBeInTheDocument()
  })

  it('rejects payment routes for users without the customer role', async () => {
    apiRequest.mockImplementation(async (path) => {
      if (path === '/api/customer/cinemas') return []
      if (path === '/api/auth/me') return { id: 8, roles: ['STAFF'], fullName: 'Staff User' }
      if (path === '/api/customer/movies') return []
      throw new Error(`Unexpected API request: ${path}`)
    })

    render(<App />)

    expect(await screen.findByRole('alert')).toHaveTextContent(/chỉ dành cho khách hàng/i)
    expect(apiRequest).not.toHaveBeenCalledWith('/api/customer/bookings/17')
    expect(apiRequest).not.toHaveBeenCalledWith('/api/customer/payments/93')
  })

  it('rejects missing or malformed route IDs visibly', async () => {
    window.history.replaceState({}, '', '/customer/payment?bookingId=abc&paymentId=93')
    apiRequest.mockImplementation(async (path) => {
      if (path === '/api/customer/cinemas') return []
      if (path === '/api/auth/me') return { id: 7, roles: ['CUSTOMER'], fullName: 'Test Customer' }
      if (path === '/api/customer/movies') return []
      throw new Error(`Unexpected API request: ${path}`)
    })

    render(<App />)

    expect(await screen.findByRole('alert')).toHaveTextContent(/đường dẫn thanh toán không hợp lệ/i)
    expect(apiRequest).not.toHaveBeenCalledWith('/api/customer/bookings/NaN')
  })
})

describe('shared footer', () => {
  beforeEach(() => {
    apiRequest.mockReset()
    window.history.replaceState({}, '', '/login')
    apiRequest.mockResolvedValue({ id: 7, roles: ['CUSTOMER'], fullName: 'Test Customer' })
  })

  afterEach(() => {
    cleanup()
    window.history.replaceState({}, '', '/')
  })

  it('renders the shared footer on authentication pages', async () => {
    render(<App />)

    expect(await screen.findByText('© 2026 NMQ Cinema')).toBeInTheDocument()
    expect(screen.getAllByRole('contentinfo')).toHaveLength(1)
  })

  it('renders the shared footer on role dashboards without the old dashboard heading', async () => {
    window.history.replaceState({}, '', '/admin')
    apiRequest.mockResolvedValue({ id: 8, roles: ['ADMIN'], fullName: 'Admin User' })

    render(<App />)

    expect(await screen.findByTestId('admin-workspace')).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Quản lý hệ thống' })).not.toBeInTheDocument()
    expect(screen.getAllByRole('contentinfo')).toHaveLength(1)
  })

  it('hides the cinema selector in staff and admin dashboard headers', async () => {
    window.history.replaceState({}, '', '/staff')
    apiRequest.mockResolvedValue({ id: 9, roles: ['STAFF'], fullName: 'Staff User' })

    render(<App />)

    expect(await screen.findByTestId('staff-workspace')).toBeInTheDocument()
    expect(screen.queryByLabelText('Chọn rạp phim')).not.toBeInTheDocument()
    expect(screen.queryByLabelText('Chọn trạng thái phim')).not.toBeInTheDocument()
  })

  it('renders policy pages linked from the footer', async () => {
    window.history.replaceState({}, '', '/dieu-khoan-su-dung')
    render(<App />)

    expect(await screen.findByRole('heading', { level: 1, name: 'Điều khoản sử dụng' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Chính sách bảo mật' }))
      .toHaveAttribute('href', '/chinh-sach-bao-mat')
    expect(screen.getAllByRole('contentinfo')).toHaveLength(1)
  })

  it('keeps the footer visible while a role dashboard is loading', () => {
    window.history.replaceState({}, '', '/customer')
    apiRequest.mockReturnValue(new Promise(() => {}))

    render(<App />)

    expect(screen.getByText('Đang tải tài khoản…')).toBeInTheDocument()
    expect(screen.getAllByRole('contentinfo')).toHaveLength(1)
  })
})

describe('customer movie favorites', () => {
  const movie = {
    id: 7,
    title: 'Phim kiểm thử',
    status: 'NOW_SHOWING',
    duration_minutes: 120,
    synopsis: 'Mô tả phim',
  }

  beforeEach(() => {
    apiRequest.mockReset()
    window.localStorage.clear()
    apiRequest.mockImplementation(async (path) => {
      if (path === '/api/customer/cinemas') return []
      if (path === '/api/auth/me') return { id: 7, roles: ['CUSTOMER'], fullName: 'Test Customer' }
      if (path === '/api/customer/movies') return [movie]
      if (path === '/api/customer/movies/favorites') return []
      if (path === '/api/customer/showtimes?movieId=7') return []
      if (path === '/api/customer/movies/7/favorite') return null
      throw new Error(`Unexpected API request: ${path}`)
    })
  })

  afterEach(() => {
    cleanup()
    window.localStorage.clear()
    window.history.replaceState({}, '', '/')
  })

  it('filters movies from the header status selector', async () => {
    window.history.replaceState({}, '', '/')
    apiRequest.mockImplementation(async (path) => {
      if (path === '/api/customer/cinemas') return [{ id: 1, name: 'Rạp 1', address: '123 Đường NMQ' }]
      if (path === '/api/auth/me') return { id: 7, roles: ['CUSTOMER'], fullName: 'Test Customer' }
      if (path === '/api/customer/movies') return [movie]
      if (path === '/api/customer/movies?status=COMING_SOON') return []
      if (path === '/api/customer/movies/favorites') return []
      throw new Error(`Unexpected API request: ${path}`)
    })
    render(<App />)

    await screen.findByRole('heading', { name: 'Phim kiểm thử' })
    expect(screen.getByLabelText('Chọn rạp phim')).toBeInTheDocument()
    expect(screen.getByLabelText('Chọn trạng thái phim')).toBeInTheDocument()
    fireEvent.change(screen.getByLabelText('Chọn rạp phim'), { target: { value: '1' } })
    expect(await screen.findByText('123 Đường NMQ')).toBeInTheDocument()
    fireEvent.change(screen.getByLabelText('Chọn trạng thái phim'), { target: { value: 'COMING_SOON' } })

    await waitFor(() => {
      expect(apiRequest.mock.calls.some(([path]) => path === '/api/customer/movies?status=COMING_SOON')).toBe(true)
    })
  })

  it('lets customers save a movie from the catalog card', async () => {
    window.history.replaceState({}, '', '/')
    render(<App />)

    expect(await screen.findByRole('heading', { name: 'Phim kiểm thử' })).toBeInTheDocument()
    fireEvent.click(await screen.findByRole('button', { name: 'Lưu phim' }))

    await waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith('/api/customer/movies/7/favorite', { method: 'POST' })
    })
  })

  it('lets customers save a movie from its detail page', async () => {
    window.history.replaceState({}, '', '/movies/7')
    render(<App />)

    expect(await screen.findByRole('heading', { name: 'Phim kiểm thử' })).toBeInTheDocument()
    fireEvent.click(await screen.findByRole('button', { name: 'Lưu phim' }))

    await waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith('/api/customer/movies/7/favorite', { method: 'POST' })
    })
  })

  it('renders the detail-page seat map using its configured dimensions and statuses', async () => {
    const seats = Array.from({ length: 30 }, (_, index) => {
      const row = String.fromCharCode(65 + Math.floor(index / 6))
      const number = (index % 6) + 1
      return {
        showtime_seat_id: index + 1,
        seat_id: index + 1,
        seat_row: row,
        seat_number: number,
        seat_code: `${row}${number}`,
        seat_type: 'REGULAR',
        status: index === 1 ? 'BOOKED' : 'AVAILABLE',
        price_vnd: 100000,
      }
    })
    apiRequest.mockImplementation(async (path) => {
      if (path === '/api/auth/me') return { id: 7, roles: ['CUSTOMER'], fullName: 'Test Customer' }
      if (path === '/api/customer/cinemas') {
        return [
          { id: 1, name: 'Rạp test' },
          { id: 2, name: 'Rạp khác' },
        ]
      }
      if (path === '/api/customer/movies') return [movie]
      if (path === '/api/customer/movies/favorites') return []
      if (path === '/api/customer/showtimes?movieId=7') {
        return [{
          id: 501,
          starts_at: '2026-12-20T10:00:00',
          cinema_name: 'Rạp test',
          auditorium_name: 'Phòng 5x6',
          regular_price_vnd: 100000,
          vip_price_vnd: 150000,
        }]
      }
      if (path === '/api/customer/showtimes?movieId=7&cinemaId=2') return []
      if (path === '/api/customer/showtimes/501/seats') {
        return { seat_rows: 5, seat_columns: 6, seats }
      }
      throw new Error(`Unexpected API request: ${path}`)
    })
    window.history.replaceState({}, '', '/movies/7')
    render(<App />)

    fireEvent.click(await screen.findByRole('button', { name: /Rạp test · Phòng 5x6/ }))

    const grid = await screen.findByRole('grid', { name: 'Sơ đồ ghế' })
    expect(grid).toHaveAttribute('data-seat-rows', '5')
    expect(grid).toHaveAttribute('data-seat-columns', '6')
    expect(grid.querySelectorAll('button')).toHaveLength(30)
    expect(screen.getByRole('button', { name: 'Ghế A1, còn trống' })).toBeEnabled()
    expect(screen.getByRole('button', { name: 'Ghế A2, đã có người chọn' })).toBeDisabled()
    expect(screen.queryByLabelText('Chọn trạng thái phim')).not.toBeInTheDocument()

    fireEvent.change(screen.getByLabelText('Chọn rạp phim'), { target: { value: '2' } })
    await waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith('/api/customer/showtimes?movieId=7&cinemaId=2')
    })
    expect(await screen.findByText(/Chưa có suất chiếu phù hợp/)).toBeInTheDocument()
  })
})
