import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import AdminWorkspace from '../workspaces/AdminWorkspace.jsx'
import { apiRequest } from '../lib/api.js'

vi.mock('../lib/api.js', async (importOriginal) => {
  const actual = await importOriginal()
  return { ...actual, apiRequest: vi.fn() }
})

describe('AdminWorkspace customer accounts', () => {
  beforeEach(() => {
    apiRequest.mockReset()
    apiRequest.mockImplementation(async (path) => {
      if (path.startsWith('/api/admin/customers')) {
        return [{
          id: 1,
          full_name: 'Nguyễn An',
          email: 'an@example.com',
          phone: '0900000000',
          roles: 'CUSTOMER',
          status: 'ACTIVE',
          created_at: '2026-01-15T10:00:00Z',
        }]
      }
      return []
    })
  })

  afterEach(cleanup)

  it('shows only customers without the role filter tabs', async () => {
    render(<AdminWorkspace />)
    fireEvent.click(screen.getByRole('button', { name: 'Tài khoản' }))
    await waitFor(() => expect(apiRequest).toHaveBeenCalledWith('/api/admin/customers'))

    expect(await screen.findByLabelText('Vai trò: Khách hàng')).toBeInTheDocument()
    expect(screen.queryByRole('group', { name: 'Lọc theo loại tài khoản' })).not.toBeInTheDocument()
    expect(apiRequest).not.toHaveBeenCalledWith('/api/admin/users')
  })

  it('searches customers by query', async () => {
    render(<AdminWorkspace />)
    fireEvent.click(screen.getByRole('button', { name: 'Tài khoản' }))
    await waitFor(() => expect(apiRequest).toHaveBeenCalledWith('/api/admin/customers'))

    fireEvent.change(screen.getByLabelText('Tìm theo tên, email hoặc số điện thoại'), {
      target: { value: 'an@example.com' },
    })
    fireEvent.submit(screen.getByRole('button', { name: 'Tìm' }).closest('form'))

    await waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith('/api/admin/customers?query=an%40example.com')
    })
  })
})

describe('AdminWorkspace movie poster upload', () => {
  beforeEach(() => {
    apiRequest.mockReset()
    apiRequest.mockImplementation(async (path) => {
      if (path === '/api/admin/media') {
        return {
          url: 'https://res.cloudinary.com/demo/image/upload/v1/cinema/posters/abc.jpg',
          contentType: 'image/jpeg',
        }
      }
      if (path === '/api/admin/movies') return []
      return []
    })
  })

  afterEach(cleanup)

  it('uploads a poster file to the media API and saves its URL with the movie', async () => {
    render(<AdminWorkspace />)
    await waitFor(() => expect(apiRequest).toHaveBeenCalledWith('/api/admin/movies'))

    fireEvent.change(screen.getByLabelText('Tên phim'), { target: { value: 'Phim Mới' } })
    fireEvent.change(screen.getByLabelText('Bắt đầu chiếu'), { target: { value: '2026-12-21' } })
    fireEvent.change(screen.getByLabelText('Kết thúc chiếu'), { target: { value: '2027-01-21' } })
    const file = new File([new Uint8Array([0xFF, 0xD8, 0xFF])], 'poster.jpg', { type: 'image/jpeg' })
    fireEvent.change(screen.getByLabelText('Tải ảnh poster lên'), { target: { files: [file] } })

    await waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith('/api/admin/media', expect.objectContaining({
        method: 'POST',
        body: expect.any(FormData),
      }))
    })
    expect(await screen.findByLabelText('Poster URL')).toHaveValue(
      'https://res.cloudinary.com/demo/image/upload/v1/cinema/posters/abc.jpg',
    )
  })

  it('shows an error when the poster upload fails', async () => {
    apiRequest.mockImplementation(async (path) => {
      if (path === '/api/admin/media') throw new Error('Không thể tải tệp lên Cloudinary')
      return []
    })
    render(<AdminWorkspace />)
    await waitFor(() => expect(apiRequest).toHaveBeenCalledWith('/api/admin/movies'))

    const file = new File([new Uint8Array([0xFF, 0xD8, 0xFF])], 'poster.jpg', { type: 'image/jpeg' })
    fireEvent.change(screen.getByLabelText('Tải ảnh poster lên'), { target: { files: [file] } })

    expect(await screen.findByRole('alert')).toHaveTextContent('Không thể tải tệp lên Cloudinary')
  })
})

describe('AdminWorkspace showtime start date', () => {
  beforeEach(() => {
    apiRequest.mockReset()
    apiRequest.mockImplementation(async (path) => {
      if (path === '/api/admin/movies') {
        return [{
          id: 3,
          title: 'Phim Sắp Chiếu',
          status: 'COMING_SOON',
          duration_minutes: 90,
          release_date: '2099-05-01',
          showing_start_date: '2099-05-01',
          showing_end_date: '2099-06-01',
        }]
      }
      if (path === '/api/admin/auditoriums') {
        return [{ id: 1, name: 'Phòng 1', cinema_id: 1, cinema_name: 'Rạp 1', cinema_status: 'ACTIVE', status: 'ACTIVE' }]
      }
      return []
    })
  })

  afterEach(cleanup)

  it('does not allow a showtime to start before the selected movie release date', async () => {
    render(<AdminWorkspace />)
    fireEvent.click(screen.getByRole('button', { name: 'Suất chiếu' }))
    await waitFor(() => expect(apiRequest).toHaveBeenCalledWith('/api/admin/showtimes'))

    const createPanel = screen.getByRole('heading', { name: 'Tạo suất chiếu' }).closest('section')
    fireEvent.change(within(createPanel).getByLabelText('Phim'), { target: { value: '3' } })

    const startInput = within(createPanel).getByLabelText('Thời gian bắt đầu')
    expect(startInput).toHaveAttribute('min', '2099-05-01T00:00')
    expect(startInput).toHaveAttribute('max', '2099-06-01T23:59')
  })

  it('rejects a showtime after the movie showing end date', async () => {
    render(<AdminWorkspace />)
    fireEvent.click(screen.getByRole('button', { name: 'Suất chiếu' }))
    await waitFor(() => expect(apiRequest).toHaveBeenCalledWith('/api/admin/showtimes'))

    const createPanel = screen.getByRole('heading', { name: 'Tạo suất chiếu' }).closest('section')
    fireEvent.change(within(createPanel).getByLabelText('Phim'), { target: { value: '3' } })
    fireEvent.change(within(createPanel).getByLabelText('Phòng'), { target: { value: '1' } })
    fireEvent.change(within(createPanel).getByLabelText('Thời gian bắt đầu'), {
      target: { value: '2099-06-02T10:00' },
    })
    fireEvent.submit(createPanel.querySelector('form'))

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Suất chiếu không được vượt quá ngày kết thúc chiếu của phim',
    )
    expect(apiRequest).not.toHaveBeenCalledWith('/api/admin/showtimes', expect.objectContaining({ method: 'POST' }))
  })
})

describe('AdminWorkspace staff creation', () => {
  beforeEach(() => {
    apiRequest.mockReset()
    apiRequest.mockImplementation(async (path) => {
      if (path === '/api/admin/staff') return []
      return []
    })
  })

  afterEach(cleanup)

  it('creates a staff account with the password entered by the admin without choosing a cinema', async () => {
    render(<AdminWorkspace />)
    fireEvent.click(screen.getByRole('button', { name: 'Nhân viên' }))
    await waitFor(() => expect(apiRequest).toHaveBeenCalledWith('/api/admin/staff'))

    expect(screen.queryByLabelText('Rạp')).not.toBeInTheDocument()
    fireEvent.change(screen.getByLabelText('Họ tên'), { target: { value: 'Nhân Viên Mới' } })
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'staff@example.com' } })
    fireEvent.change(screen.getByLabelText('Số điện thoại'), { target: { value: '0900000099' } })
    fireEvent.change(screen.getByLabelText('Mật khẩu'), { target: { value: 'staff-pass-123' } })
    fireEvent.submit(screen.getByRole('button', { name: 'Tạo tài khoản' }).closest('form'))

    await waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith('/api/admin/staff', {
        method: 'POST',
        body: JSON.stringify({
          fullName: 'Nhân Viên Mới',
          email: 'staff@example.com',
          phone: '0900000099',
          password: 'staff-pass-123',
        }),
      })
    })
  })

  it('deletes a staff account from the staff list after confirmation', async () => {
    apiRequest.mockImplementation(async (path, options = {}) => {
      if (path === '/api/admin/staff' && (!options.method || options.method === 'GET')) {
        return [{
          id: 9,
          full_name: 'Nhân Viên Cũ',
          staff_code: 'STF-0009',
          email: 'old.staff@example.com',
          phone: '0900000009',
          cinema_name: null,
          status: 'ACTIVE',
        }]
      }
      if (path === '/api/admin/staff/9' && options.method === 'DELETE') return null
      return []
    })
    const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(true)
    render(<AdminWorkspace />)
    fireEvent.click(screen.getByRole('button', { name: 'Nhân viên' }))

    expect(await screen.findByText('Nhân Viên Cũ')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Xóa tài khoản' }))

    await waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith('/api/admin/staff/9', { method: 'DELETE' })
    })
    confirmSpy.mockRestore()
  })
})

describe('AdminWorkspace movie showing start', () => {
  beforeEach(() => {
    apiRequest.mockReset()
    apiRequest.mockImplementation(async (path) => {
      if (path === '/api/admin/movies') return []
      return []
    })
  })

  afterEach(cleanup)

  it('requires the showing start date to be on or after the release date', async () => {
    render(<AdminWorkspace />)
    await waitFor(() => expect(apiRequest).toHaveBeenCalledWith('/api/admin/movies'))

    fireEvent.change(screen.getByLabelText('Tên phim'), { target: { value: 'Phim Mới' } })
    fireEvent.change(screen.getByLabelText('Ngày phát hành'), { target: { value: '2027-02-01' } })
    fireEvent.change(screen.getByLabelText('Bắt đầu chiếu'), { target: { value: '2027-01-15' } })
    fireEvent.change(screen.getByLabelText('Kết thúc chiếu'), { target: { value: '2027-03-01' } })

    expect(screen.getByLabelText('Bắt đầu chiếu')).toHaveAttribute('min', '2027-02-01')
    fireEvent.submit(screen.getByRole('button', { name: 'Thêm phim' }).closest('form'))
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Ngày bắt đầu chiếu phải từ ngày phát hành phim trở đi',
    )
    expect(apiRequest).not.toHaveBeenCalledWith('/api/admin/movies', expect.objectContaining({ method: 'POST' }))
  })
})
