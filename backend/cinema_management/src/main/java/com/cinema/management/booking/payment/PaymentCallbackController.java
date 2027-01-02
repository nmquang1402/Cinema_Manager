package com.cinema.management.booking.payment;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.cinema.management.booking.payment.provider.PaymentProviderService;
import com.cinema.management.common.ApiException;

@RestController
public class PaymentCallbackController {

	private final PaymentProviderService paymentProviderService;
	private final BookingPaymentService bookingPaymentService;

	public PaymentCallbackController(
			PaymentProviderService paymentProviderService, BookingPaymentService bookingPaymentService) {
		this.paymentProviderService = paymentProviderService;
		this.bookingPaymentService = bookingPaymentService;
	}

	@PostMapping("/api/payments/momo/ipn")
	public ResponseEntity<Map<String, Object>> momoIpn(@RequestBody Map<String, Object> payload) {
		var notification = paymentProviderService.verifyMomoNotification(payload);
		bookingPaymentService.confirmProviderPayment(notification);
		return ResponseEntity.ok(Map.of("resultCode", 0, "message", "Success"));
	}

	@PostMapping("/api/payments/zalopay/callback")
	public Map<String, Object> zalopayCallback(@RequestBody Map<String, Object> payload) {
		Object data = payload.get("data");
		Object mac = payload.get("mac");
		if (!(data instanceof String json) || !(mac instanceof String signature)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Thông báo ZaloPay không hợp lệ");
		}
		var notification = paymentProviderService.verifyZaloPayNotification(json, signature);
		bookingPaymentService.confirmProviderPayment(notification);
		return Map.of("return_code", 1, "return_message", "success");
	}

	@PostMapping(value = "/api/payments/sepay/webhook", consumes = MediaType.APPLICATION_JSON_VALUE)
	public Map<String, Object> sepayWebhook(
			@RequestHeader(value = "Authorization", required = false) String authorization,
			@RequestBody Map<String, Object> payload) {
		return handleSepayWebhook(authorization, payload);
	}

	@PostMapping(value = "/api/payments/sepay/webhook",
			consumes = {MediaType.APPLICATION_FORM_URLENCODED_VALUE, MediaType.MULTIPART_FORM_DATA_VALUE})
	public Map<String, Object> sepayWebhookForm(
			@RequestHeader(value = "Authorization", required = false) String authorization,
			@RequestParam Map<String, String> payload) {
		return handleSepayWebhook(authorization, new LinkedHashMap<>(payload));
	}

	private Map<String, Object> handleSepayWebhook(String authorization, Map<String, Object> payload) {
		var notification = paymentProviderService.verifySepayWebhook(authorization, payload);
		notification.ifPresent(bookingPaymentService::confirmProviderPayment);
		return Map.of("success", true);
	}
}
