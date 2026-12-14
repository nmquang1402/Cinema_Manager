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
      if (path === '/api/customer/tickets' || path === '/api/customer/ticket-passes'
        || path === '/api/customer/movies/recommendations') return []
      if (path === '/api/customer/bookings/17/payments') return { id: 93 }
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
})
