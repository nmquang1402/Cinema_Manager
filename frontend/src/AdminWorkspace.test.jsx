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
