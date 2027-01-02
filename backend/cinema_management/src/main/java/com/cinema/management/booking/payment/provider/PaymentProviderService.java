package com.cinema.management.booking.payment.provider;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.cinema.management.common.ApiException;
import tools.jackson.databind.ObjectMapper;

@Service
public class PaymentProviderService {

	private final MomoPaymentGateway momoGateway;
	private final ZaloPayPaymentGateway zalopayGateway;
	private final SepayPaymentGateway sepayGateway;

	public PaymentProviderService(
			ObjectMapper objectMapper,
			org.springframework.web.client.RestClient.Builder restClientBuilder,
			@Value("${app.payment.public-base-url:http://localhost:8080}") String publicBaseUrl,
			@Value("${app.payment.momo.partner-code:}") String momoPartnerCode,
			@Value("${app.payment.momo.access-key:}") String momoAccessKey,
			@Value("${app.payment.momo.secret-key:}") String momoSecretKey,
			@Value("${app.payment.zalopay.app-id:}") String zalopayAppId,
			@Value("${app.payment.zalopay.key1:}") String zalopayKey1,
			@Value("${app.payment.zalopay.key2:}") String zalopayKey2,
			@Value("${app.payment.sepay.bank-code:}") String sepayBankCode,
			@Value("${app.payment.sepay.account-number:}") String sepayAccountNumber,
			@Value("${app.payment.sepay.account-holder:}") String sepayAccountHolder,
			@Value("${app.payment.sepay.webhook-api-key:}") String sepayWebhookApiKey,
			@Value("${app.payment.momo.create-url:}") String momoCreateUrl,
			@Value("${app.payment.momo.query-url:}") String momoQueryUrl,
			@Value("${app.payment.zalopay.create-url:}") String zalopayCreateUrl,
			@Value("${app.payment.zalopay.query-url:}") String zalopayQueryUrl) {
		String baseUrl = trimTrailingSlash(publicBaseUrl);
		ProviderHttpClient httpClient = new ProviderHttpClient(restClientBuilder);
		this.momoGateway = new MomoPaymentGateway(
				httpClient,
				baseUrl,
				momoPartnerCode,
				momoAccessKey,
				momoSecretKey,
				endpointOrDefault(momoCreateUrl, MomoPaymentGateway.DEFAULT_CREATE_URL),
				endpointOrDefault(momoQueryUrl, MomoPaymentGateway.DEFAULT_QUERY_URL));
		this.zalopayGateway = new ZaloPayPaymentGateway(
				httpClient,
				objectMapper,
				baseUrl,
				zalopayAppId,
				zalopayKey1,
				zalopayKey2,
				endpointOrDefault(zalopayCreateUrl, ZaloPayPaymentGateway.DEFAULT_CREATE_URL),
				endpointOrDefault(zalopayQueryUrl, ZaloPayPaymentGateway.DEFAULT_QUERY_URL));
		this.sepayGateway = new SepayPaymentGateway(
				sepayBankCode,
				sepayAccountNumber,
				sepayAccountHolder,
				sepayWebhookApiKey);
	}

	private static String endpointOrDefault(String configured, String fallback) {
		return configured == null || configured.isBlank() ? fallback : configured.trim();
	}

	public Map<String, Object> createPayment(
			String provider, String orderId, String bookingCode, long amount, long userId) {
		return switch (provider) {
			case "MOMO" -> momoGateway.createMomoPayment(orderId, bookingCode, amount);
			case "ZALOPAY" -> zalopayGateway.createZaloPayPayment(orderId, bookingCode, amount, userId);
			case "SEPAY" -> sepayGateway.createSepayPayment(orderId, amount);
			default -> throw new ApiException(HttpStatus.BAD_REQUEST, "Phương thức thanh toán không hợp lệ");
		};
	}

	public ProviderNotification verifyMomoNotification(Map<String, Object> request) {
		return momoGateway.verifyMomoNotification(request);
	}

	public ProviderNotification verifyZaloPayNotification(String data, String signature) {
		return zalopayGateway.verifyZaloPayNotification(data, signature);
	}

	/**
	 * Extracts a SePay payment code (SP...) from the free-form transfer content.
	 */
	public static Optional<String> extractSepayPaymentCode(String content) {
		return SepayPaymentGateway.extractPaymentCode(content);
	}

	/**
	 * Verifies the incoming SePay webhook and maps an incoming bank transfer to a payment
	 * notification. Only money-in transfers carrying a valid payment code are relevant.
	 */
	public Optional<ProviderNotification> verifySepayWebhook(
			String authorization, Map<String, Object> payload) {
		return sepayGateway.verifySepayWebhook(authorization, payload);
	}

	/**
	 * Queries the payment provider for a pending order when webhook delivery is delayed or missed.
	 */
	public Optional<ProviderNotification> queryPaymentStatus(String provider, String orderId) {
		return switch (provider) {
			case "MOMO" -> momoGateway.queryMomoPayment(orderId);
			case "ZALOPAY" -> zalopayGateway.queryZaloPayPayment(orderId);
			default -> Optional.empty();
		};
	}

	static ApiException providerError(String provider, Object message) {
		String detail = PaymentResponseNormalizer.text(message);
		return new ApiException(HttpStatus.BAD_GATEWAY,
				detail.isBlank() ? provider + " từ chối yêu cầu thanh toán" : provider + ": " + detail);
	}

	static void requireConfigured(String first, String second, String third, String provider) {
		if (first.isBlank() || second.isBlank() || third.isBlank()) {
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
					"Chưa cấu hình thông tin " + provider + " trong biến môi trường");
		}
	}

	static String hmacSha256(String secret, String value) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
		} catch (java.security.GeneralSecurityException exception) {
			throw new IllegalStateException("Không thể ký yêu cầu thanh toán", exception);
		}
	}

	static boolean signatureMatches(String secret, String value, String signature) {
		if (signature.isBlank()) {
			return false;
		}
		byte[] expected = hmacSha256(secret, value).getBytes(StandardCharsets.US_ASCII);
		byte[] actual = signature.toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.US_ASCII);
		return MessageDigest.isEqual(expected, actual);
	}

	private static String trimTrailingSlash(String value) {
		return value.replaceAll("/+$", "");
	}

	public record ProviderNotification(
			String provider, String orderId, long amount, String providerTransactionId, boolean successful) {
	}
}
