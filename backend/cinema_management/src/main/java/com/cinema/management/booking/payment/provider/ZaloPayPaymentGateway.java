package com.cinema.management.booking.payment.provider;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;

import com.cinema.management.booking.payment.provider.PaymentProviderService.ProviderNotification;
import com.cinema.management.common.ApiException;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

public class ZaloPayPaymentGateway {

	static final String DEFAULT_CREATE_URL = "https://sb-openapi.zalopay.vn/v2/create";
	static final String DEFAULT_QUERY_URL = "https://sb-openapi.zalopay.vn/v2/query";
	private static final DateTimeFormatter ZALOPAY_DATE = DateTimeFormatter.ofPattern("yyMMdd")
			.withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

	private final ProviderHttpClient httpClient;
	private final ObjectMapper objectMapper;
	private final String publicBaseUrl;
	private final String zalopayAppId;
	private final String zalopayKey1;
	private final String zalopayKey2;
	private final String zalopayCreateUrl;
	private final String zalopayQueryUrl;

	public ZaloPayPaymentGateway(
			ProviderHttpClient httpClient,
			ObjectMapper objectMapper,
			String publicBaseUrl,
			String zalopayAppId,
			String zalopayKey1,
			String zalopayKey2,
			String zalopayCreateUrl,
			String zalopayQueryUrl) {
		this.httpClient = httpClient;
		this.objectMapper = objectMapper;
		this.publicBaseUrl = publicBaseUrl;
		this.zalopayAppId = zalopayAppId;
		this.zalopayKey1 = zalopayKey1;
		this.zalopayKey2 = zalopayKey2;
		this.zalopayCreateUrl = zalopayCreateUrl;
		this.zalopayQueryUrl = zalopayQueryUrl;
	}

	Map<String, Object> createZaloPayPayment(
			String orderId, String bookingCode, long amount, long userId) {
		PaymentProviderService.requireConfigured(zalopayAppId, zalopayKey1, zalopayKey2, "ZaloPay");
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
		request.put("mac", PaymentProviderService.hmacSha256(zalopayKey1, macInput));
		Map<String, Object> response = httpClient.post(zalopayCreateUrl, request, "ZaloPay");
		if (PaymentResponseNormalizer.number(response.get("return_code")) != 1) {
			throw PaymentProviderService.providerError("ZaloPay", response.get("return_message"));
		}
		return PaymentResponseNormalizer.normalize(
				PaymentResponseNormalizer.text(response.get("qr_code")),
				PaymentResponseNormalizer.text(response.get("qr_image_url")),
				PaymentResponseNormalizer.text(response.get("order_url")),
				"ZaloPay");
	}

	Optional<ProviderNotification> queryZaloPayPayment(String orderId) {
		PaymentProviderService.requireConfigured(zalopayAppId, zalopayKey1, zalopayKey2, "ZaloPay");
		String macInput = String.join("|", zalopayAppId, orderId, zalopayKey1);
		Map<String, Object> request = new LinkedHashMap<>();
		request.put("app_id", Long.parseLong(zalopayAppId));
		request.put("app_trans_id", orderId);
		request.put("mac", PaymentProviderService.hmacSha256(zalopayKey1, macInput));
		Map<String, Object> response = httpClient.post(zalopayQueryUrl, request, "ZaloPay");
		long returnCode = PaymentResponseNormalizer.number(response.get("return_code"));
		if (returnCode == 1) {
			return Optional.of(new ProviderNotification(
					"ZALOPAY",
					orderId,
					PaymentResponseNormalizer.number(response.get("amount")),
					PaymentResponseNormalizer.text(response.get("zp_trans_id")),
					true));
		}
		if (returnCode == 2) {
			long amount = PaymentResponseNormalizer.number(response.get("amount"));
			long subReturnCode = PaymentResponseNormalizer.number(response.get("sub_return_code"));
			if (amount > 0 && subReturnCode != -101) {
				return Optional.of(new ProviderNotification(
						"ZALOPAY",
						orderId,
						amount,
						PaymentResponseNormalizer.text(response.get("zp_trans_id")),
						false));
			}
		}
		return Optional.empty();
	}

	ProviderNotification verifyZaloPayNotification(String data, String signature) {
		PaymentProviderService.requireConfigured(zalopayAppId, zalopayKey1, zalopayKey2, "ZaloPay");
		if (!PaymentProviderService.signatureMatches(zalopayKey2, data, signature)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Chữ ký thông báo ZaloPay không hợp lệ");
		}
		try {
			Map<String, Object> payload = objectMapper.readValue(data, new TypeReference<>() {
			});
			if (PaymentResponseNormalizer.number(payload.get("app_id"))
					!= PaymentResponseNormalizer.number(zalopayAppId)) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "Thông báo không thuộc ứng dụng ZaloPay này");
			}
			return new ProviderNotification(
					"ZALOPAY",
					PaymentResponseNormalizer.text(payload.get("app_trans_id")),
					PaymentResponseNormalizer.number(payload.get("amount")),
					PaymentResponseNormalizer.text(payload.get("zp_trans_id")),
					PaymentResponseNormalizer.number(payload.get("status")) == 1);
		} catch (JacksonException exception) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Dữ liệu thông báo ZaloPay không hợp lệ");
		}
	}

	private String json(Object value) {
		try {
			return objectMapper.writeValueAsString(value);
		} catch (JacksonException exception) {
			throw new IllegalStateException("Không thể tạo dữ liệu yêu cầu thanh toán", exception);
		}
	}
}
