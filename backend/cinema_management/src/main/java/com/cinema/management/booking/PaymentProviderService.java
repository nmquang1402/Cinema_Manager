package com.cinema.management.booking;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.cinema.management.common.ApiException;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
public class PaymentProviderService {

	private static final String DEFAULT_MOMO_CREATE_URL = "https://test-payment.momo.vn/v2/gateway/api/create";
	private static final String DEFAULT_MOMO_QUERY_URL = "https://test-payment.momo.vn/v2/gateway/api/query";
	private static final String DEFAULT_ZALOPAY_CREATE_URL = "https://sb-openapi.zalopay.vn/v2/create";
	private static final String DEFAULT_ZALOPAY_QUERY_URL = "https://sb-openapi.zalopay.vn/v2/query";
	private static final DateTimeFormatter ZALOPAY_DATE = DateTimeFormatter.ofPattern("yyMMdd")
			.withZone(ZoneId.of("Asia/Ho_Chi_Minh"));
	private static final String SEPAY_QR_IMAGE_URL = "https://vietqr.app/img";
	private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
			+ "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
	private static final Pattern SEPAY_PAYMENT_CODE = Pattern.compile(
			"(?i)(?<![A-Z0-9])SP[0-9A-Z]{6,}(?![A-Z0-9])");

	private final RestClient restClient;
	private final ObjectMapper objectMapper;
	private final String publicBaseUrl;
	private final String momoPartnerCode;
	private final String momoAccessKey;
	private final String momoSecretKey;
	private final String zalopayAppId;
	private final String zalopayKey1;
	private final String zalopayKey2;
	private final String sepayBankCode;
	private final String sepayAccountNumber;
	private final String sepayAccountHolder;
	private final String sepayWebhookApiKey;
	private final String momoCreateUrl;
	private final String momoQueryUrl;
	private final String zalopayCreateUrl;
	private final String zalopayQueryUrl;

	public PaymentProviderService(
			ObjectMapper objectMapper,
			RestClient.Builder restClientBuilder,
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
		this.restClient = restClientBuilder
				.defaultHeader(HttpHeaders.USER_AGENT, USER_AGENT)
				.defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
				.build();
		this.objectMapper = objectMapper;
		this.publicBaseUrl = trimTrailingSlash(publicBaseUrl);
		this.momoPartnerCode = momoPartnerCode;
		this.momoAccessKey = momoAccessKey;
		this.momoSecretKey = momoSecretKey;
		this.zalopayAppId = zalopayAppId;
		this.zalopayKey1 = zalopayKey1;
		this.zalopayKey2 = zalopayKey2;
		this.sepayBankCode = sepayBankCode;
		this.sepayAccountNumber = sepayAccountNumber;
		this.sepayAccountHolder = sepayAccountHolder;
		this.sepayWebhookApiKey = sepayWebhookApiKey;
		this.momoCreateUrl = endpointOrDefault(momoCreateUrl, DEFAULT_MOMO_CREATE_URL);
		this.momoQueryUrl = endpointOrDefault(momoQueryUrl, DEFAULT_MOMO_QUERY_URL);
		this.zalopayCreateUrl = endpointOrDefault(zalopayCreateUrl, DEFAULT_ZALOPAY_CREATE_URL);
		this.zalopayQueryUrl = endpointOrDefault(zalopayQueryUrl, DEFAULT_ZALOPAY_QUERY_URL);
	}

	private static String endpointOrDefault(String configured, String fallback) {
		return configured == null || configured.isBlank() ? fallback : configured.trim();
	}

	public Map<String, Object> createPayment(
			String provider, String orderId, String bookingCode, long amount, long userId) {
		return switch (provider) {
			case "MOMO" -> createMomoPayment(orderId, bookingCode, amount);
			case "ZALOPAY" -> createZaloPayPayment(orderId, bookingCode, amount, userId);
			case "SEPAY" -> createSepayPayment(orderId, amount);
			default -> throw new ApiException(HttpStatus.BAD_REQUEST, "Phương thức thanh toán không hợp lệ");
		};
	}

	public ProviderNotification verifyMomoNotification(Map<String, Object> request) {
		requireConfigured(momoPartnerCode, momoAccessKey, momoSecretKey, "MoMo");
		String signature = text(request.get("signature"));
		String rawSignature = String.join("&",
				"accessKey=" + momoAccessKey,
				"amount=" + text(request.get("amount")),
				"extraData=" + text(request.get("extraData")),
				"message=" + text(request.get("message")),
				"orderId=" + text(request.get("orderId")),
				"orderInfo=" + text(request.get("orderInfo")),
				"orderType=" + text(request.get("orderType")),
				"partnerCode=" + text(request.get("partnerCode")),
				"payType=" + text(request.get("payType")),
				"requestId=" + text(request.get("requestId")),
				"responseTime=" + text(request.get("responseTime")),
				"resultCode=" + text(request.get("resultCode")),
				"transId=" + text(request.get("transId")));
		if (!signatureMatches(momoSecretKey, rawSignature, signature)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Chữ ký thông báo MoMo không hợp lệ");
		}
		if (!momoPartnerCode.equals(text(request.get("partnerCode")))) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Thông báo không thuộc ứng dụng MoMo này");
		}
		return new ProviderNotification(
				"MOMO",
				text(request.get("orderId")),
				number(request.get("amount")),
				text(request.get("transId")),
				number(request.get("resultCode")) == 0);
	}

	public ProviderNotification verifyZaloPayNotification(String data, String signature) {
		requireConfigured(zalopayAppId, zalopayKey1, zalopayKey2, "ZaloPay");
		if (!signatureMatches(zalopayKey2, data, signature)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Chữ ký thông báo ZaloPay không hợp lệ");
		}
		try {
			Map<String, Object> payload = objectMapper.readValue(data, new TypeReference<>() {
			});
			if (number(payload.get("app_id")) != number(zalopayAppId)) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "Thông báo không thuộc ứng dụng ZaloPay này");
			}
			return new ProviderNotification(
					"ZALOPAY",
					text(payload.get("app_trans_id")),
					number(payload.get("amount")),
					text(payload.get("zp_trans_id")),
					number(payload.get("status")) == 1);
		} catch (JacksonException exception) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Dữ liệu thông báo ZaloPay không hợp lệ");
		}
	}

	private Map<String, Object> createMomoPayment(String orderId, String bookingCode, long amount) {
		requireConfigured(momoPartnerCode, momoAccessKey, momoSecretKey, "MoMo");
		String redirectUrl = publicBaseUrl + "/customer";
		String ipnUrl = publicBaseUrl + "/api/payments/momo/ipn";
		String orderInfo = "Thanh toan don ve " + bookingCode;
		String extraData = "";
		String requestType = "captureWallet";
		String rawSignature = String.join("&",
				"accessKey=" + momoAccessKey,
				"amount=" + amount,
				"extraData=" + extraData,
				"ipnUrl=" + ipnUrl,
				"orderId=" + orderId,
				"orderInfo=" + orderInfo,
				"partnerCode=" + momoPartnerCode,
				"redirectUrl=" + redirectUrl,
				"requestId=" + orderId,
				"requestType=" + requestType);
		Map<String, Object> request = new LinkedHashMap<>();
		request.put("partnerCode", momoPartnerCode);
		request.put("requestId", orderId);
		request.put("orderId", orderId);
		request.put("amount", amount);
		request.put("orderInfo", orderInfo);
		request.put("redirectUrl", redirectUrl);
		request.put("ipnUrl", ipnUrl);
		request.put("extraData", extraData);
		request.put("requestType", requestType);
		request.put("lang", "vi");
		request.put("signature", hmacSha256(momoSecretKey, rawSignature));
		Map<String, Object> response = post(momoCreateUrl, request, "MoMo");
		if (number(response.get("resultCode")) != 0) {
			throw providerError("MoMo", response.get("message"));
		}
		return normalizePaymentResponse(
				text(response.get("qrCodeUrl")),
				firstText(response.get("qrImageUrl"), response.get("qr_image_url")),
				text(response.get("payUrl")),
				"MoMo");
	}

	private Map<String, Object> createZaloPayPayment(
			String orderId, String bookingCode, long amount, long userId) {
		requireConfigured(zalopayAppId, zalopayKey1, zalopayKey2, "ZaloPay");
		long appTime = Instant.now().toEpochMilli();
		String item = "[]";
		String embedData = json(Map.of("redirecturl", publicBaseUrl + "/customer"));
		String description = "Thanh toan don ve " + bookingCode;
		String macInput = String.join("|",
				zalopayAppId, orderId, Long.toString(userId), Long.toString(amount),
				Long.toString(appTime), embedData, item);
		Map<String, Object> request = new LinkedHashMap<>();
		request.put("app_id", Long.parseLong(zalopayAppId));
		request.put("app_user", Long.toString(userId));
		request.put("app_time", appTime);
		request.put("amount", amount);
		request.put("app_trans_id", orderId);
		request.put("embed_data", embedData);
		request.put("item", item);
		request.put("description", description);
		request.put("bank_code", "");
		if (publicBaseUrl.startsWith("https://")) {
			request.put("callback_url", publicBaseUrl + "/api/payments/zalopay/callback");
		}
		request.put("mac", hmacSha256(zalopayKey1, macInput));
		Map<String, Object> response = post(zalopayCreateUrl, request, "ZaloPay");
		if (number(response.get("return_code")) != 1) {
			throw providerError("ZaloPay", response.get("return_message"));
		}
		return normalizePaymentResponse(
				text(response.get("qr_code")),
				text(response.get("qr_image_url")),
				text(response.get("order_url")),
				"ZaloPay");
	}

	private Map<String, Object> createSepayPayment(String orderId, long amount) {
		requireConfigured(sepayBankCode, sepayAccountNumber, sepayAccountHolder, "SePay");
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
	public static Optional<String> extractSepayPaymentCode(String content) {
		if (content == null || content.isBlank()) {
			return Optional.empty();
		}
		Matcher matcher = SEPAY_PAYMENT_CODE.matcher(content.toUpperCase(java.util.Locale.ROOT));
		return matcher.find() ? Optional.of(matcher.group()) : Optional.empty();
	}

	/**
	 * Verifies the incoming SePay webhook and maps an incoming bank transfer to a payment
	 * notification. Only money-in transfers carrying a valid payment code are relevant.
	 */
	public Optional<ProviderNotification> verifySepayWebhook(
			String authorization, Map<String, Object> payload) {
		requireConfigured(sepayBankCode, sepayAccountNumber, sepayAccountHolder, "SePay");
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
		if (!"in".equalsIgnoreCase(text(payload.get("transferType")))) {
			return Optional.empty();
		}
		String content = text(payload.get("content"));
		String code = text(payload.get("code"));
		Optional<String> paymentCode = extractSepayPaymentCode(content)
				.or(() -> extractSepayPaymentCode(code));
		if (paymentCode.isEmpty()) {
			return Optional.empty();
		}
		long amount = number(payload.get("transferAmount"));
		if (amount <= 0) {
			return Optional.empty();
		}
		String reference = text(payload.get("referenceCode"));
		if (reference.isBlank()) {
			reference = text(payload.get("id"));
		}
		return Optional.of(new ProviderNotification(
				"SEPAY", paymentCode.get(), amount, reference, true));
	}

	private Map<String, Object> normalizePaymentResponse(
			String qrValue, String imageValue, String checkoutValue, String provider) {
		String checkoutUrl = isPaymentUrl(checkoutValue) ? checkoutValue.trim() : "";
		String qrImageUrl = isImageUrl(imageValue) ? imageValue.trim() : "";
		String qrPayload = "";

		if (isImageData(qrValue)) {
			qrImageUrl = qrValue.trim();
		} else if (!isHtmlDocument(qrValue)) {
			qrPayload = qrValue.trim();
		}
		if (qrPayload.isBlank() && qrImageUrl.isBlank() && !checkoutUrl.isBlank()) {
			qrPayload = checkoutUrl;
		}
		if (qrPayload.isBlank() && qrImageUrl.isBlank()) {
			throw new ApiException(HttpStatus.BAD_GATEWAY,
					provider + " không trả về mã QR hoặc đường dẫn thanh toán hợp lệ");
		}
		return Map.of(
				"qrPayload", qrPayload,
				"qrImageUrl", qrImageUrl,
				"checkoutUrl", checkoutUrl);
	}

	private static boolean isHtmlDocument(String value) {
		String trimmed = value == null ? "" : value.stripLeading();
		return trimmed.startsWith("<") && trimmed.indexOf('>') > 1;
	}

	private static boolean isPaymentUrl(String value) {
		if (value == null || value.isBlank() || isHtmlDocument(value)) {
			return false;
		}
		try {
			URI uri = URI.create(value.trim());
			String scheme = uri.getScheme();
			return scheme != null
					&& java.util.Set.of("http", "https", "momo", "zalopay")
							.contains(scheme.toLowerCase(java.util.Locale.ROOT))
					&& !uri.getSchemeSpecificPart().isBlank();
		} catch (IllegalArgumentException exception) {
			return false;
		}
	}

	private static boolean isImageUrl(String value) {
		if (value == null || value.isBlank()) {
			return false;
		}
		if (isImageData(value)) {
			return true;
		}
		try {
			URI uri = URI.create(value.trim());
			return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
					&& uri.getHost() != null;
		} catch (IllegalArgumentException exception) {
			return false;
		}
	}

	private static boolean isImageData(String value) {
		return value != null && value.startsWith("data:image/");
	}

	private static String firstText(Object first, Object second) {
		String value = text(first);
		return value.isBlank() ? text(second) : value;
	}

	/**
	 * Queries the payment provider for a pending order when webhook delivery is delayed or missed.
	 */
	public Optional<ProviderNotification> queryPaymentStatus(String provider, String orderId) {
		return switch (provider) {
			case "MOMO" -> queryMomoPayment(orderId);
			case "ZALOPAY" -> queryZaloPayPayment(orderId);
			default -> Optional.empty();
		};
	}

	private Optional<ProviderNotification> queryMomoPayment(String orderId) {
		requireConfigured(momoPartnerCode, momoAccessKey, momoSecretKey, "MoMo");
		String requestId = UUID.randomUUID().toString();
		String rawSignature = String.join("&",
				"accessKey=" + momoAccessKey,
				"orderId=" + orderId,
				"partnerCode=" + momoPartnerCode,
				"requestId=" + requestId);
		Map<String, Object> request = new LinkedHashMap<>();
		request.put("partnerCode", momoPartnerCode);
		request.put("requestId", requestId);
		request.put("orderId", orderId);
		request.put("lang", "vi");
		request.put("signature", hmacSha256(momoSecretKey, rawSignature));
		Map<String, Object> response = post(momoQueryUrl, request, "MoMo");
		long resultCode = number(response.get("resultCode"));
		if (resultCode == 0) {
			return Optional.of(new ProviderNotification(
					"MOMO",
					orderId,
					number(response.get("amount")),
					text(response.get("transId")),
					true));
		}
		if (resultCode == 1005 || resultCode == 1006 || resultCode == 49) {
			long amount = number(response.get("amount"));
			if (amount > 0) {
				return Optional.of(new ProviderNotification(
						"MOMO",
						orderId,
						amount,
						text(response.get("transId")),
						false));
			}
		}
		return Optional.empty();
	}

	private Optional<ProviderNotification> queryZaloPayPayment(String orderId) {
		requireConfigured(zalopayAppId, zalopayKey1, zalopayKey2, "ZaloPay");
		String macInput = String.join("|", zalopayAppId, orderId, zalopayKey1);
		Map<String, Object> request = new LinkedHashMap<>();
		request.put("app_id", Long.parseLong(zalopayAppId));
		request.put("app_trans_id", orderId);
		request.put("mac", hmacSha256(zalopayKey1, macInput));
		Map<String, Object> response = post(zalopayQueryUrl, request, "ZaloPay");
		long returnCode = number(response.get("return_code"));
		if (returnCode == 1) {
			return Optional.of(new ProviderNotification(
					"ZALOPAY",
					orderId,
					number(response.get("amount")),
					text(response.get("zp_trans_id")),
					true));
		}
		if (returnCode == 2) {
			long amount = number(response.get("amount"));
			long subReturnCode = number(response.get("sub_return_code"));
			if (amount > 0 && subReturnCode != -101) {
				return Optional.of(new ProviderNotification(
						"ZALOPAY",
						orderId,
						amount,
						text(response.get("zp_trans_id")),
						false));
			}
		}
		return Optional.empty();
	}

	private Map<String, Object> post(String endpoint, Map<String, Object> body, String provider) {
		try {
			Map<String, Object> response = restClient.post()
					.uri(endpoint)
					.contentType(MediaType.APPLICATION_JSON)
					.body(body)
					.retrieve()
					.body(new ParameterizedTypeReference<>() {
					});
			if (response == null) {
				throw new ApiException(HttpStatus.BAD_GATEWAY, provider + " trả về phản hồi rỗng");
			}
			return response;
		} catch (RestClientException exception) {
			throw new ApiException(HttpStatus.BAD_GATEWAY, "Không thể kết nối cổng thanh toán " + provider);
		}
	}

	private String json(Object value) {
		try {
			return objectMapper.writeValueAsString(value);
		} catch (JacksonException exception) {
			throw new IllegalStateException("Không thể tạo dữ liệu yêu cầu thanh toán", exception);
		}
	}

	private static ApiException providerError(String provider, Object message) {
		String detail = text(message);
		return new ApiException(HttpStatus.BAD_GATEWAY,
				detail.isBlank() ? provider + " từ chối yêu cầu thanh toán" : provider + ": " + detail);
	}

	private static void requireConfigured(String first, String second, String third, String provider) {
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

	private static boolean signatureMatches(String secret, String value, String signature) {
		if (signature.isBlank()) {
			return false;
		}
		byte[] expected = hmacSha256(secret, value).getBytes(StandardCharsets.US_ASCII);
		byte[] actual = signature.toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.US_ASCII);
		return MessageDigest.isEqual(expected, actual);
	}

	private static String text(Object value) {
		return value == null ? "" : value.toString();
	}

	private static long number(Object value) {
		if (value instanceof Number number) {
			return number.longValue();
		}
		try {
			return Long.parseLong(text(value));
		} catch (NumberFormatException exception) {
			return Long.MIN_VALUE;
		}
	}

	private static String trimTrailingSlash(String value) {
		return value.replaceAll("/+$", "");
	}

	public record ProviderNotification(
			String provider, String orderId, long amount, String providerTransactionId, boolean successful) {
	}
}
