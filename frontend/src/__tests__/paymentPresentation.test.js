import { describe, expect, it } from 'vitest'
import { getPaymentPresentation } from '../lib/paymentPresentation.js'

describe('getPaymentPresentation', () => {
  it('renders provider image data directly instead of encoding it as a QR payload', () => {
    const qrImageUrl = 'data:image/png;base64,abc123'

    expect(getPaymentPresentation({
      qr_image_url: qrImageUrl,
      checkout_url: 'https://pay.example/order/1',
    })).toEqual({
      qrImageUrl,
      qrPayload: '',
      checkoutUrl: 'https://pay.example/order/1',
    })
  })

  it('keeps a provider QR payload separate from its checkout URL', () => {
    expect(getPaymentPresentation({
      qr_payload: '000201010212-PAYMENT-QR',
      checkout_url: 'https://pay.example/order/2',
    })).toEqual({
      qrImageUrl: '',
      qrPayload: '000201010212-PAYMENT-QR',
      checkoutUrl: 'https://pay.example/order/2',
    })
  })

  it('uses a checkout URL as the QR payload when no provider QR is available', () => {
    expect(getPaymentPresentation({
      checkout_url: 'https://pay.example/order/3',
    })).toEqual({
      qrImageUrl: '',
      qrPayload: 'https://pay.example/order/3',
      checkoutUrl: 'https://pay.example/order/3',
    })
  })

  it('never exposes provider HTML as QR data', () => {
    const presentation = getPaymentPresentation({
      qr_payload: '<html><body>payment page</body></html>',
      checkout_url: 'https://pay.example/order/4',
    })

    expect(presentation.qrImageUrl).toBe('')
    expect(presentation.qrPayload).not.toContain('<html')
    expect(presentation.checkoutUrl).toBe('https://pay.example/order/4')
  })
})
