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

const REGISTER_MESSAGE = 'Hãy nhập mã OTP đã gửi tới customer@example.com để hoàn tất đăng ký'
const VERIFY_MESSAGE = 'Xác thực email thành công. Bạn có thể đăng nhập.'

function mockApi({
  register = () => Promise.resolve({ email: 'customer@example.com', message: REGISTER_MESSAGE }),
  verify = () => Promise.resolve({ email: 'customer@example.com', message: VERIFY_MESSAGE }),
  resend = () => Promise.resolve({ message: 'Nếu thông tin đăng ký còn hiệu lực, mã OTP mới sẽ được gửi trong giây lát' }),
} = {}) {
  apiRequest.mockImplementation((path, options) => {
    if (path === '/api/customer/cinemas') return Promise.resolve([])
    if (path === '/api/auth/me') {
      const error = new Error('Vui lòng đăng nhập')
      error.status = 401
      return Promise.reject(error)
    }
    if (path === '/api/auth/register' && options?.method === 'POST') return register(JSON.parse(options.body))
    if (path === '/api/auth/register/verify' && options?.method === 'POST') return verify(JSON.parse(options.body))
    if (path === '/api/auth/register/resend' && options?.method === 'POST') return resend(JSON.parse(options.body))
    return Promise.reject(new Error(`Unexpected API request: ${options?.method || 'GET'} ${path}`))
  })
}

function callsTo(path) {
  return apiRequest.mock.calls.filter(([calledPath]) => calledPath === path)
}

function fillRegistration() {
  fireEvent.change(screen.getByLabelText('Họ và tên'), { target: { value: 'Nguyen Van A' } })
  fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'customer@example.com' } })
  fireEvent.change(screen.getByLabelText(/Số điện thoại/), { target: { value: '0900000111' } })
  fireEvent.change(screen.getByLabelText('Mật khẩu'), { target: { value: 'safe-password-123' } })
  fireEvent.change(screen.getByLabelText('Xác nhận mật khẩu'), { target: { value: 'safe-password-123' } })
}

async function goToOtpStep() {
  render(<App />)
  fillRegistration()
  fireEvent.click(screen.getByRole('button', { name: 'Tạo tài khoản' }))
  await screen.findByLabelText('Mã OTP')
}

describe('register page with email verification', () => {
  beforeEach(() => {
    apiRequest.mockReset()
    window.history.replaceState({}, '', '/register')
    mockApi()
  })

  afterEach(() => {
    cleanup()
    window.history.replaceState({}, '', '/')
  })

  it('blocks registration when passwords do not match', async () => {
    render(<App />)
    fillRegistration()
    fireEvent.change(screen.getByLabelText('Xác nhận mật khẩu'), { target: { value: 'different-password' } })
    fireEvent.click(screen.getByRole('button', { name: 'Tạo tài khoản' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Mật khẩu xác nhận không khớp.')
    expect(callsTo('/api/auth/register')).toHaveLength(0)
  })

  it('submits registration then asks for the email OTP', async () => {
    await goToOtpStep()

    expect(screen.getByText(REGISTER_MESSAGE)).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Xác thực email' })).toBeInTheDocument()
    expect(screen.queryByLabelText('Họ và tên')).not.toBeInTheDocument()
    expect(screen.queryByLabelText('Mật khẩu')).not.toBeInTheDocument()
    expect(screen.getByLabelText('Email')).toBeDisabled()
    expect(screen.getByLabelText('Mã OTP')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: /Gửi lại mã/ })).toBeDisabled()
    await waitFor(() => expect(callsTo('/api/auth/register')).toHaveLength(1))
    expect(JSON.parse(callsTo('/api/auth/register')[0][1].body)).toEqual({
      fullName: 'Nguyen Van A',
      email: 'customer@example.com',
      phone: '0900000111',
      password: 'safe-password-123',
    })
    expect(callsTo('/api/auth/register/verify')).toHaveLength(0)
  })

  it('rejects an invalid OTP format without calling verify', async () => {
    await goToOtpStep()

    fireEvent.change(screen.getByLabelText('Mã OTP'), { target: { value: '12ab56' } })
    fireEvent.submit(screen.getByRole('button', { name: 'Xác nhận email' }).closest('form'))

    expect(await screen.findByRole('alert')).toHaveTextContent('Mã OTP phải gồm 6 chữ số.')
    expect(callsTo('/api/auth/register/verify')).toHaveLength(0)
  })

  it('verifies the OTP, shows success and offers a login link', async () => {
    await goToOtpStep()

    fireEvent.change(screen.getByLabelText('Mã OTP'), { target: { value: '123456' } })
    fireEvent.click(screen.getByRole('button', { name: 'Xác nhận email' }))

    expect(await screen.findByText(VERIFY_MESSAGE)).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Đã xác thực email' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Đăng nhập ngay' })).toHaveAttribute('href', '/login')
    expect(screen.queryByLabelText('Mã OTP')).not.toBeInTheDocument()
    expect(callsTo('/api/auth/register/verify')).toHaveLength(1)
    expect(JSON.parse(callsTo('/api/auth/register/verify')[0][1].body)).toEqual({
      email: 'customer@example.com',
      otp: '123456',
    })
  })

  it('lets the customer go back and change the registration email', async () => {
    await goToOtpStep()

    fireEvent.click(screen.getByRole('button', { name: 'Đổi email khác' }))

    expect(screen.queryByLabelText('Mã OTP')).not.toBeInTheDocument()
    expect(screen.getByLabelText('Email')).toBeEnabled()
    expect(screen.getByRole('button', { name: 'Tạo tài khoản' })).toBeInTheDocument()
    expect(screen.getByLabelText('Họ và tên')).toHaveValue('Nguyen Van A')
  })

  it('shows the backend error and keeps the form when registration is rejected', async () => {
    mockApi({
      register: () => {
        const error = new Error('Email đã tồn tại')
        error.status = 409
        return Promise.reject(error)
      },
    })
    render(<App />)
    fillRegistration()
    fireEvent.click(screen.getByRole('button', { name: 'Tạo tài khoản' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Email đã tồn tại')
    expect(screen.getByLabelText('Họ và tên')).toBeInTheDocument()
    expect(screen.queryByLabelText('Mã OTP')).not.toBeInTheDocument()
  })
})
