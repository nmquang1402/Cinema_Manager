package com.cinema.management.booking.payment.provider;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;

import com.cinema.management.booking.payment.provider.PaymentProviderService.ProviderNotification;
import com.cinema.management.common.ApiException;

public class SepayPaymentGateway {

	private static final String SEPAY_QR_IMAGE_URL = "https://vietqr.app/img";
	private static final Pattern SEPAY_PAYMENT_CODE = Pattern.compile(
			"(?i)(?<![A-Z0-9])SP[0-9A-Z]{6,}(?![A-Z0-9])");

	private final String sepayBankCode;
	private final String sepayAccountNumber;
	private final String sepayAccountHolder;
	private final String sepayWebhookApiKey;

	public SepayPaymentGateway(
			String sepayBankCode,
			String sepayAccountNumber,
			String sepayAccountHolder,
			String sepayWebhookApiKey) {
		this.sepayBankCode = sepayBankCode;
		this.sepayAccountNumber = sepayAccountNumber;
		this.sepayAccountHolder = sepayAccountHolder;
		this.sepayWebhookApiKey = sepayWebhookApiKey;
	}

	Map<String, Object> createSepayPayment(String orderId, long amount) {
		PaymentProviderService.requireConfigured(sepayBankCode, sepayAccountNumber, sepayAccountHolder, "SePay");
		if (orderId == null || !orderId.matches("[A-Za-z0-9]{6,50}")) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Mã thanh toán SePay không hợp lệ");
		}
		String qrImageUrl = SEPAY_QR_IMAGE_URL
				+ "?acc=" + encode(sepayAccountNumber)
				+ "&bank=" + encode(sepayBankCode)
				+ "&amount=" + amount
				+ "&des=" + encode(orderId)
				+ "&template=compact";
		return Map.of(
				"qrPayload", "",
				"qrImageUrl", qrImageUrl,
				"checkoutUrl", "");
	}

	private static String encode(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
	}

	/**
	 * Extracts a SePay payment code (SP...) from the free-form transfer content.
	 */
	public static Optional<String> extractPaymentCode(String content) {
		if (content == null || content.isBlank()) {
			return Optional.empty();
		}
		Matcher matcher = SEPAY_PAYMENT_CODE.matcher(content.toUpperCase(java.util.Locale.ROOT));
		return matcher.find() ? Optional.of(matcher.group()) : Optional.empty();
	}

	Optional<ProviderNotification> verifySepayWebhook(
			String authorization, Map<String, Object> payload) {
		PaymentProviderService.requireConfigured(sepayBankCode, sepayAccountNumber, sepayAccountHolder, "SePay");
		if (sepayWebhookApiKey.isBlank()) {
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
					"Chưa cấu hình khóa webhook SePay");
		}
		String expected = "Apikey " + sepayWebhookApiKey;
		if (authorization == null || !MessageDigest.isEqual(
				expected.getBytes(StandardCharsets.UTF_8),
				authorization.getBytes(StandardCharsets.UTF_8))) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "Không xác thực được webhook SePay");
		}
		if (!"in".equalsIgnoreCase(PaymentResponseNormalizer.text(payload.get("transferType")))) {
			return Optional.empty();
		}
		String content = PaymentResponseNormalizer.text(payload.get("content"));
		String code = PaymentResponseNormalizer.text(payload.get("code"));
		Optional<String> paymentCode = extractPaymentCode(content)
				.or(() -> extractPaymentCode(code));
		if (paymentCode.isEmpty()) {
			return Optional.empty();
		}
		long amount = PaymentResponseNormalizer.number(payload.get("transferAmount"));
		if (amount <= 0) {
			return Optional.empty();
		}
		String reference = PaymentResponseNormalizer.text(payload.get("referenceCode"));
		if (reference.isBlank()) {
			reference = PaymentResponseNormalizer.text(payload.get("id"));
		}
		return Optional.of(new ProviderNotification(
				"SEPAY", paymentCode.get(), amount, reference, true));
	}
}
