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

const REQUEST_MESSAGE = 'Nếu email đã đăng ký, mã OTP sẽ được gửi trong giây lát'
const CONFIRM_MESSAGE = 'Đặt lại mật khẩu thành công'

function mockApi({ request = () => Promise.resolve({ message: REQUEST_MESSAGE }), confirm = () => Promise.resolve({ message: CONFIRM_MESSAGE }) } = {}) {
  apiRequest.mockImplementation((path, options) => {
    if (path === '/api/customer/cinemas') return Promise.resolve([])
    if (path === '/api/auth/me') {
      const error = new Error('Vui lòng đăng nhập')
      error.status = 401
      return Promise.reject(error)
    }
    if (path === '/api/auth/password-reset/request' && options?.method === 'POST') return request(JSON.parse(options.body))
    if (path === '/api/auth/password-reset/confirm' && options?.method === 'POST') return confirm(JSON.parse(options.body))
    return Promise.reject(new Error(`Unexpected API request: ${options?.method || 'GET'} ${path}`))
  })
}

function callsTo(path) {
  return apiRequest.mock.calls.filter(([calledPath]) => calledPath === path)
}

async function goToOtpStep() {
  render(<App />)
  fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'customer@example.com' } })
  fireEvent.click(screen.getByRole('button', { name: 'Gửi yêu cầu OTP' }))
  await screen.findByLabelText('Mã OTP')
}

describe('forgot password page', () => {
  beforeEach(() => {
    apiRequest.mockReset()
    window.history.replaceState({}, '', '/reset-password')
    mockApi()
  })

  afterEach(() => {
    cleanup()
    window.history.replaceState({}, '', '/')
  })

  it('requests an OTP first, then reveals the confirmation fields', async () => {
    render(<App />)

    expect(screen.queryByLabelText('Mã OTP')).not.toBeInTheDocument()
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'customer@example.com' } })
    fireEvent.click(screen.getByRole('button', { name: 'Gửi yêu cầu OTP' }))

    expect(await screen.findByText(REQUEST_MESSAGE)).toBeInTheDocument()
    expect(screen.getByLabelText('Mã OTP')).toBeInTheDocument()
    expect(screen.getByLabelText('Mật khẩu mới')).toBeInTheDocument()
    expect(screen.getByLabelText('Xác nhận mật khẩu mới')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: /Gửi lại mã/ })).toBeDisabled()
    await waitFor(() => expect(callsTo('/api/auth/password-reset/request')).toHaveLength(1))
    expect(callsTo('/api/auth/password-reset/request')[0][1]).toMatchObject({ method: 'POST' })
    expect(JSON.parse(callsTo('/api/auth/password-reset/request')[0][1].body)).toEqual({ email: 'customer@example.com' })
    expect(callsTo('/api/auth/password-reset/confirm')).toHaveLength(0)
  })

  it('blocks confirmation when the new passwords do not match', async () => {
    await goToOtpStep()

    fireEvent.change(screen.getByLabelText('Mã OTP'), { target: { value: '123456' } })
    fireEvent.change(screen.getByLabelText('Mật khẩu mới'), { target: { value: 'new-password-123' } })
    fireEvent.change(screen.getByLabelText('Xác nhận mật khẩu mới'), { target: { value: 'other-password-123' } })
    fireEvent.click(screen.getByRole('button', { name: 'Xác nhận OTP' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Mật khẩu mới xác nhận không khớp.')
    expect(callsTo('/api/auth/password-reset/confirm')).toHaveLength(0)
  })

  it('rejects an OTP that is not six digits without calling the API', async () => {
    await goToOtpStep()

    fireEvent.change(screen.getByLabelText('Mã OTP'), { target: { value: '12ab56' } })
    fireEvent.change(screen.getByLabelText('Mật khẩu mới'), { target: { value: 'new-password-123' } })
    fireEvent.change(screen.getByLabelText('Xác nhận mật khẩu mới'), { target: { value: 'new-password-123' } })
    fireEvent.submit(screen.getByRole('button', { name: 'Xác nhận OTP' }).closest('form'))

    expect(await screen.findByRole('alert')).toHaveTextContent('Mã OTP phải gồm 6 chữ số.')
    expect(callsTo('/api/auth/password-reset/confirm')).toHaveLength(0)
  })

  it('confirms the OTP, shows success and offers a login link', async () => {
    await goToOtpStep()

    fireEvent.change(screen.getByLabelText('Mã OTP'), { target: { value: '123456' } })
    fireEvent.change(screen.getByLabelText('Mật khẩu mới'), { target: { value: 'new-password-123' } })
    fireEvent.change(screen.getByLabelText('Xác nhận mật khẩu mới'), { target: { value: 'new-password-123' } })
    fireEvent.click(screen.getByRole('button', { name: 'Xác nhận OTP' }))

    expect(await screen.findByText(CONFIRM_MESSAGE)).toBeInTheDocument()
    const loginLink = screen.getByRole('link', { name: 'Đăng nhập ngay' })
    expect(loginLink).toHaveAttribute('href', '/login')
    expect(screen.queryByLabelText('Mã OTP')).not.toBeInTheDocument()
    expect(callsTo('/api/auth/password-reset/confirm')).toHaveLength(1)
    expect(JSON.parse(callsTo('/api/auth/password-reset/confirm')[0][1].body)).toEqual({
      email: 'customer@example.com',
      otp: '123456',
      newPassword: 'new-password-123',
    })
  })

  it('lets the customer switch back to another email', async () => {
    await goToOtpStep()

    fireEvent.click(screen.getByRole('button', { name: 'Đổi email khác' }))

    expect(screen.queryByLabelText('Mã OTP')).not.toBeInTheDocument()
    expect(screen.getByLabelText('Email')).toBeEnabled()
    expect(screen.getByRole('button', { name: 'Gửi yêu cầu OTP' })).toBeInTheDocument()
  })

  it('shows the backend error and keeps the email step when OTP delivery is unavailable', async () => {
    mockApi({
      request: () => {
        const error = new Error('Chưa cấu hình phương thức gửi mã OTP')
        error.status = 503
        return Promise.reject(error)
      },
    })
    render(<App />)

    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'customer@example.com' } })
    fireEvent.click(screen.getByRole('button', { name: 'Gửi yêu cầu OTP' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Chưa cấu hình phương thức gửi mã OTP')
    expect(screen.queryByLabelText('Mã OTP')).not.toBeInTheDocument()
  })
})
