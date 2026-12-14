function isImageSource(value) {
  if (value.startsWith('data:image/')) return true

  try {
    const url = new URL(value)
    return ['http:', 'https:'].includes(url.protocol) && Boolean(url.hostname)
  } catch {
    return false
  }
}

function isPaymentUrl(value) {
  try {
    const url = new URL(value)
    return ['http:', 'https:', 'momo:', 'zalopay:'].includes(url.protocol)
      && (['momo:', 'zalopay:'].includes(url.protocol) || Boolean(url.hostname))
  } catch {
    return false
  }
}

function isHtmlLike(value) {
  return /^<\s*(?:!doctype\b|\/?[a-z][^>]*>)/i.test(value.trimStart())
}

export function getPaymentPresentation(payment = {}) {
  const imageCandidate = String(payment.qr_image_url || '')
  const qrCandidate = String(payment.qr_payload || payment.qr_code_url || '')
  const checkoutCandidate = String(payment.checkout_url || '')
  const qrImageUrl = imageCandidate && isImageSource(imageCandidate)
    ? imageCandidate
    : qrCandidate.startsWith('data:image/')
      ? qrCandidate
      : ''
  const checkoutUrl = isPaymentUrl(checkoutCandidate) ? checkoutCandidate : ''
  const qrPayload = qrImageUrl || isHtmlLike(qrCandidate)
    ? ''
    : qrCandidate.trim() || checkoutUrl

  return { qrImageUrl, qrPayload, checkoutUrl }
}
