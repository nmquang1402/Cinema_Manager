package com.cinema.management.booking.payment.provider;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;

import com.cinema.management.booking.payment.provider.PaymentProviderService.ProviderNotification;
import com.cinema.management.common.ApiException;

public class MomoPaymentGateway {

	static final String DEFAULT_CREATE_URL = "https://test-payment.momo.vn/v2/gateway/api/create";
	static final String DEFAULT_QUERY_URL = "https://test-payment.momo.vn/v2/gateway/api/query";

	private final ProviderHttpClient httpClient;
	private final String publicBaseUrl;
	private final String momoPartnerCode;
	private final String momoAccessKey;
	private final String momoSecretKey;
	private final String momoCreateUrl;
	private final String momoQueryUrl;

	public MomoPaymentGateway(
			ProviderHttpClient httpClient,
			String publicBaseUrl,
			String momoPartnerCode,
			String momoAccessKey,
			String momoSecretKey,
			String momoCreateUrl,
			String momoQueryUrl) {
		this.httpClient = httpClient;
		this.publicBaseUrl = publicBaseUrl;
		this.momoPartnerCode = momoPartnerCode;
		this.momoAccessKey = momoAccessKey;
		this.momoSecretKey = momoSecretKey;
		this.momoCreateUrl = momoCreateUrl;
		this.momoQueryUrl = momoQueryUrl;
	}

	Map<String, Object> createMomoPayment(String orderId, String bookingCode, long amount) {
		PaymentProviderService.requireConfigured(momoPartnerCode, momoAccessKey, momoSecretKey, "MoMo");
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
		request.put("signature", PaymentProviderService.hmacSha256(momoSecretKey, rawSignature));
		Map<String, Object> response = httpClient.post(momoCreateUrl, request, "MoMo");
		if (PaymentResponseNormalizer.number(response.get("resultCode")) != 0) {
			throw PaymentProviderService.providerError("MoMo", response.get("message"));
		}
		return PaymentResponseNormalizer.normalize(
				PaymentResponseNormalizer.text(response.get("qrCodeUrl")),
				PaymentResponseNormalizer.firstText(response.get("qrImageUrl"), response.get("qr_image_url")),
				PaymentResponseNormalizer.text(response.get("payUrl")),
				"MoMo");
	}

	Optional<ProviderNotification> queryMomoPayment(String orderId) {
		PaymentProviderService.requireConfigured(momoPartnerCode, momoAccessKey, momoSecretKey, "MoMo");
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
		request.put("signature", PaymentProviderService.hmacSha256(momoSecretKey, rawSignature));
		Map<String, Object> response = httpClient.post(momoQueryUrl, request, "MoMo");
		long resultCode = PaymentResponseNormalizer.number(response.get("resultCode"));
		if (resultCode == 0) {
			return Optional.of(new ProviderNotification(
					"MOMO",
					orderId,
					PaymentResponseNormalizer.number(response.get("amount")),
					PaymentResponseNormalizer.text(response.get("transId")),
					true));
		}
		if (resultCode == 1005 || resultCode == 1006 || resultCode == 49) {
			long amount = PaymentResponseNormalizer.number(response.get("amount"));
			if (amount > 0) {
				return Optional.of(new ProviderNotification(
						"MOMO",
						orderId,
						amount,
						PaymentResponseNormalizer.text(response.get("transId")),
						false));
			}
		}
		return Optional.empty();
	}

	ProviderNotification verifyMomoNotification(Map<String, Object> request) {
		PaymentProviderService.requireConfigured(momoPartnerCode, momoAccessKey, momoSecretKey, "MoMo");
		String signature = PaymentResponseNormalizer.text(request.get("signature"));
		String rawSignature = String.join("&",
				"accessKey=" + momoAccessKey,
				"amount=" + PaymentResponseNormalizer.text(request.get("amount")),
				"extraData=" + PaymentResponseNormalizer.text(request.get("extraData")),
				"message=" + PaymentResponseNormalizer.text(request.get("message")),
				"orderId=" + PaymentResponseNormalizer.text(request.get("orderId")),
				"orderInfo=" + PaymentResponseNormalizer.text(request.get("orderInfo")),
				"orderType=" + PaymentResponseNormalizer.text(request.get("orderType")),
				"partnerCode=" + PaymentResponseNormalizer.text(request.get("partnerCode")),
				"payType=" + PaymentResponseNormalizer.text(request.get("payType")),
				"requestId=" + PaymentResponseNormalizer.text(request.get("requestId")),
				"responseTime=" + PaymentResponseNormalizer.text(request.get("responseTime")),
				"resultCode=" + PaymentResponseNormalizer.text(request.get("resultCode")),
				"transId=" + PaymentResponseNormalizer.text(request.get("transId")));
		if (!PaymentProviderService.signatureMatches(momoSecretKey, rawSignature, signature)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Chữ ký thông báo MoMo không hợp lệ");
		}
		if (!momoPartnerCode.equals(PaymentResponseNormalizer.text(request.get("partnerCode")))) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Thông báo không thuộc ứng dụng MoMo này");
		}
		return new ProviderNotification(
				"MOMO",
				PaymentResponseNormalizer.text(request.get("orderId")),
				PaymentResponseNormalizer.number(request.get("amount")),
				PaymentResponseNormalizer.text(request.get("transId")),
				PaymentResponseNormalizer.number(request.get("resultCode")) == 0);
	}
}
