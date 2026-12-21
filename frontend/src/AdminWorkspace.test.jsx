import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import AdminWorkspace from './AdminWorkspace.jsx'
import { apiRequest } from './api.js'

vi.mock('./api.js', async (importOriginal) => {
  const actual = await importOriginal()
  return { ...actual, apiRequest: vi.fn() }
})

describe('AdminWorkspace account roles', () => {
  beforeEach(() => {
    apiRequest.mockReset()
    apiRequest.mockImplementation(async (path) => {
      if (path.startsWith('/api/admin/users')) {
        return [{
          id: 1,
          full_name: 'Nguyễn An',
          email: 'an@example.com',
          phone: '0900000000',
          roles: 'CUSTOMER,STAFF',
          status: 'ACTIVE',
          created_at: '2026-01-15T10:00:00Z',
        }]
      }
      return []
    })
  })

  afterEach(cleanup)

  async function openAccounts() {
    render(<AdminWorkspace />)
    fireEvent.click(screen.getByRole('button', { name: 'Tài khoản' }))
    await waitFor(() => expect(apiRequest).toHaveBeenCalledWith('/api/admin/users'))
  }

  it('filters users by each role and omits the role parameter for all accounts', async () => {
    await openAccounts()
    const roleFilters = within(screen.getByRole('group', { name: 'Lọc theo loại tài khoản' }))

    for (const [label, role] of [
      ['Khách hàng', 'CUSTOMER'],
      ['Nhân viên', 'STAFF'],
      ['Quản trị viên', 'ADMIN'],
    ]) {
      fireEvent.click(roleFilters.getByRole('button', { name: label }))
      await waitFor(() => expect(apiRequest).toHaveBeenLastCalledWith(`/api/admin/users?role=${role}`))
    }

    fireEvent.click(roleFilters.getByRole('button', { name: 'Tất cả' }))
    await waitFor(() => expect(apiRequest).toHaveBeenLastCalledWith('/api/admin/users'))
    expect(apiRequest).not.toHaveBeenCalledWith('/api/admin/users?role=ALL')
  })

  it('shows every assigned role with a localized label', async () => {
    await openAccounts()

    expect(await screen.findByLabelText('Vai trò: Khách hàng, Nhân viên')).toBeInTheDocument()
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
