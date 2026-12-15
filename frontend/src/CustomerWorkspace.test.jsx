import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import CustomerWorkspace from './CustomerWorkspace.jsx'
import { apiRequest } from './api.js'

vi.mock('./api.js', async (importOriginal) => {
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

    await waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith('/api/customer/bookings/17/payments', {
        method: 'POST',
        body: JSON.stringify({ provider: 'MOMO' }),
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

  it('saves and unsaves a movie from the booking workspace', async () => {
    apiRequest.mockImplementation(async (path) => {
      if (path === '/api/customer/movies') return [movie]
      if (path === '/api/customer/bookings' || path === '/api/customer/tickets'
        || path === '/api/customer/movies/favorites') return []
      if (path.startsWith('/api/customer/showtimes?')) return []
      if (path === '/api/customer/movies/17/favorite') return null
      throw new Error(`Unexpected API request: ${path}`)
    })

    render(<CustomerWorkspace initialTab="booking" />)

    fireEvent.click(await screen.findByRole('button', { name: 'Lưu phim' }))
    await waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith('/api/customer/movies/17/favorite', { method: 'POST' })
    })
    fireEvent.click(await screen.findByRole('button', { name: 'Bỏ lưu' }))
    await waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith('/api/customer/movies/17/favorite', { method: 'DELETE' })
    })
  })
})
