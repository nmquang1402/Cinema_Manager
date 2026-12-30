export async function apiRequest(path, options = {}) {
  const method = options.method || 'GET'
  const headers = { ...options.headers }

  if (method !== 'GET' && method !== 'HEAD') {
    const csrfResponse = await fetch('/api/auth/csrf', { credentials: 'include' })
    if (!csrfResponse.ok) {
      const error = new Error('Không thể xác thực yêu cầu. Vui lòng tải lại trang.')
      error.status = csrfResponse.status
      throw error
    }
    const { token } = await csrfResponse.json()
    headers['X-XSRF-TOKEN'] = token
  }

  const isFormData = options.body instanceof FormData
  if (options.body && !isFormData) headers['Content-Type'] = 'application/json'
  const response = await fetch(path, { ...options, method, headers, credentials: 'include' })
  const contentType = response.headers.get('content-type') || ''
  const data = response.status === 204
    ? null
    : contentType.includes('application/json')
      ? await response.json()
      : await response.text()

  if (!response.ok) {
    const message = typeof data === 'string'
      ? data.trim()
      : [data?.message, data?.detail, typeof data?.error === 'string' ? data.error : data?.error?.message, data?.title]
        .find((value) => typeof value === 'string' && value.trim())
    const error = new Error(message || `Có lỗi xảy ra (HTTP ${response.status}). Vui lòng thử lại.`)
    error.status = response.status
    throw error
  }
  return data
}

export function formatMoney(value) {
  return new Intl.NumberFormat('vi-VN', {
    style: 'currency',
    currency: 'VND',
    maximumFractionDigits: 0,
  }).format(Number(value) || 0)
}

export function formatDateTime(value) {
  if (!value) return '—'
  const text = String(value)
  const date = new Date(/[zZ]|[+-]\d\d:\d\d$/.test(text) ? text : `${text.replace(' ', 'T')}Z`)
  return Number.isNaN(date.getTime())
    ? text
    : new Intl.DateTimeFormat('vi-VN', {
      dateStyle: 'medium',
      timeStyle: 'short',
      timeZone: 'Asia/Ho_Chi_Minh',
    }).format(date)
}

export function errorMessage(error) {
  return typeof error?.message === 'string' && error.message !== '[object Object]'
    ? error.message
    : 'Có lỗi xảy ra. Vui lòng thử lại.'
}
