import { useState } from 'react'
import { apiRequest, errorMessage } from '../lib/api.js'

const welcomeMessage = {
  role: 'assistant',
  content: 'Xin chào! Tôi có thể tư vấn phim, lịch chiếu và giữ ghế giúp bạn.',
}

export default function ChatWidget({ onBookingCreated }) {
  const [open, setOpen] = useState(false)
  const [messages, setMessages] = useState([welcomeMessage])
  const [input, setInput] = useState('')
  const [conversationId, setConversationId] = useState(null)
  const [booking, setBooking] = useState(null)
  const [error, setError] = useState('')
  const [sending, setSending] = useState(false)

  async function sendMessage(event) {
    event.preventDefault()
    const message = input.trim()
    if (!message || sending) return
    setError('')
    setSending(true)
    setInput('')
    setMessages((current) => [...current, { role: 'user', content: message }])
    try {
      const body = conversationId ? { conversationId, message } : { message }
      const response = await apiRequest('/api/customer/chat', {
        method: 'POST',
        body: JSON.stringify(body),
      })
      setConversationId(response.conversationId)
      setMessages((current) => [...current, { role: 'assistant', content: response.reply }])
      if (response.booking) {
        setBooking(response.booking)
        onBookingCreated?.()
      }
    } catch (requestError) {
      setError(errorMessage(requestError))
    } finally {
      setSending(false)
    }
  }

  return (
    <div className="chat-widget">
      {open && (
        <section className="chat-panel" aria-label="Trợ lý AI đặt vé">
          <header className="chat-header">
            <strong>Trợ lý NMQ AI</strong>
            <button type="button" className="chat-close" aria-label="Đóng trợ lý AI" onClick={() => setOpen(false)}>
              ×
            </button>
          </header>
          <div className="chat-messages" role="log" aria-live="polite">
            {messages.map((item, index) => (
              <p className={`chat-message ${item.role}`} key={`${item.role}-${index}`}>{item.content}</p>
            ))}
            {sending && <p className="chat-message assistant">Đang soạn câu trả lời…</p>}
          </div>
          {error && <p className="form-message error-message" role="alert">{error}</p>}
          {booking && (
            <p className="chat-booking-note">
              Đơn <strong>{booking.booking_code}</strong> đã được giữ ghế.{' '}
              <a href="/customer?tab=bookings">Chọn phương thức thanh toán</a>
            </p>
          )}
          <form className="chat-form" onSubmit={sendMessage}>
            <input
              aria-label="Nhập tin nhắn cho trợ lý"
              value={input}
              onChange={(event) => setInput(event.target.value)}
              placeholder="Hỏi về phim, lịch chiếu hoặc đặt vé…"
              maxLength={2000}
              disabled={sending}
            />
            <button className="submit-button compact" type="submit" disabled={sending || !input.trim()}>
              Gửi
            </button>
          </form>
        </section>
      )}
      <button
        type="button"
        className="chat-toggle"
        aria-label={open ? 'Thu gọn ChatBot' : 'Mở ChatBot'}
        onClick={() => setOpen((current) => !current)}
      >
        {open ? '×' : 'ChatBot'}
      </button>
    </div>
  )
}
