import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { afterEach, describe, expect, it, vi } from 'vitest'
import ChatWidget from '../components/ChatWidget.jsx'
import { apiRequest } from '../lib/api.js'

vi.mock('../lib/api.js', async (importOriginal) => {
  const actual = await importOriginal()
  return { ...actual, apiRequest: vi.fn() }
})

describe('ChatWidget', () => {
  afterEach(() => {
    cleanup()
    apiRequest.mockReset()
  })

  it('sends messages with the conversation id returned by the backend', async () => {
    apiRequest.mockImplementation(async (path) => {
      if (path === '/api/customer/chat') {
        return { conversationId: 5, reply: 'Phim Dải Ngân Hà đang chiếu lúc 18:00.', booking: null }
      }
      throw new Error(`Unexpected API request: ${path}`)
    })
    render(<ChatWidget />)

    fireEvent.click(screen.getByRole('button', { name: 'Mở ChatBot' }))
    expect(screen.getByText(/Xin chào! Tôi có thể tư vấn phim/)).toBeInTheDocument()

    fireEvent.change(screen.getByLabelText('Nhập tin nhắn cho trợ lý'), {
      target: { value: 'Có phim gì đang chiếu?' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Gửi' }))

    expect(await screen.findByText('Phim Dải Ngân Hà đang chiếu lúc 18:00.')).toBeInTheDocument()
    expect(apiRequest).toHaveBeenCalledWith('/api/customer/chat', {
      method: 'POST',
      body: JSON.stringify({ message: 'Có phim gì đang chiếu?' }),
    })

    fireEvent.change(screen.getByLabelText('Nhập tin nhắn cho trợ lý'), {
      target: { value: 'Đặt ghế A1' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Gửi' }))
    await waitFor(() => expect(apiRequest).toHaveBeenLastCalledWith('/api/customer/chat', {
      method: 'POST',
      body: JSON.stringify({ conversationId: 5, message: 'Đặt ghế A1' }),
    }))
  })

  it('shows the payment link and notifies the workspace when a booking is held', async () => {
    const onBookingCreated = vi.fn()
    apiRequest.mockResolvedValue({
      conversationId: 8,
      reply: 'Đã giữ ghế thành công!',
      booking: { id: 17, booking_code: 'LM-ABC' },
    })
    render(<ChatWidget onBookingCreated={onBookingCreated} />)

    fireEvent.click(screen.getByRole('button', { name: 'Mở ChatBot' }))
    fireEvent.change(screen.getByLabelText('Nhập tin nhắn cho trợ lý'), {
      target: { value: 'Xác nhận' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Gửi' }))

    const link = await screen.findByRole('link', { name: 'Chọn phương thức thanh toán' })
    expect(link).toHaveAttribute('href', '/customer?tab=bookings')
    expect(screen.getByText('LM-ABC')).toBeInTheDocument()
    expect(onBookingCreated).toHaveBeenCalledTimes(1)
  })

  it('shows backend errors without losing the chat panel', async () => {
    apiRequest.mockRejectedValue(new Error('Trợ lý AI chưa được cấu hình.'))
    render(<ChatWidget />)

    fireEvent.click(screen.getByRole('button', { name: 'Mở ChatBot' }))
    fireEvent.change(screen.getByLabelText('Nhập tin nhắn cho trợ lý'), {
      target: { value: 'Xin chào' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Gửi' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Trợ lý AI chưa được cấu hình.')
    expect(screen.getByLabelText('Nhập tin nhắn cho trợ lý')).toBeInTheDocument()
  })
})
