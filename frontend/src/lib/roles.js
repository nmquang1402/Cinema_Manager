export const roleLabels = {
  CUSTOMER: 'Khách hàng',
  STAFF: 'Nhân viên',
  ADMIN: 'Quản trị viên',
}

export const roleHomes = {
  CUSTOMER: '/',
  STAFF: '/staff',
  ADMIN: '/admin',
}

export function homeForUser(user) {
  if (user?.roles?.includes('ADMIN')) return roleHomes.ADMIN
  if (user?.roles?.includes('STAFF')) return roleHomes.STAFF
  if (user?.roles?.includes('CUSTOMER')) return roleHomes.CUSTOMER
  return '/'
}
