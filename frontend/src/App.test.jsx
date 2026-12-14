import { cleanup, render, screen } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from './App.jsx'
import { apiRequest } from './api.js'

vi.mock('./api.js', async (importOriginal) => {
  const actual = await importOriginal()
  return { ...actual, apiRequest: vi.fn() }
})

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
      if (path === '/api/auth/me') return { id: 7, roles: ['CUSTOMER'], fullName: 'Test Customer' }
      if (path === '/api/customer/movies') return []
      if (path === '/api/customer/bookings/17') {
        return { id: 17, booking_code: 'LM-17', total_amount_vnd: 120000 }
      }
      if (path === '/api/customer/payments/93') {
        return {
          id: 93,
          booking_id: 17,
          provider: 'MOMO',
          status: 'PENDING',
          qr_payload: '000201010212-PAYMENT-QR',
        }
      }
      throw new Error(`Unexpected API request: ${path}`)
    })

    render(<App />)

    expect(await screen.findByText('Thanh toán đơn LM-17')).toBeInTheDocument()
    expect(apiRequest.mock.calls.some(([path]) => path === '/api/customer/bookings/17')).toBe(true)
    expect(apiRequest).toHaveBeenCalledWith('/api/customer/payments/93')
    expect(apiRequest.mock.calls.some(([path]) => path.endsWith('/payments') && path.includes('/bookings/')))
      .toBe(false)
  })

  it('rejects payment routes for users without the customer role', async () => {
    apiRequest.mockImplementation(async (path) => {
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
      if (path === '/api/auth/me') return { id: 7, roles: ['CUSTOMER'], fullName: 'Test Customer' }
      if (path === '/api/customer/movies') return []
      throw new Error(`Unexpected API request: ${path}`)
    })

    render(<App />)

    expect(await screen.findByRole('alert')).toHaveTextContent(/đường dẫn thanh toán không hợp lệ/i)
    expect(apiRequest).not.toHaveBeenCalledWith('/api/customer/bookings/NaN')
  })
})
