package com.cinema.management.booking;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import com.cinema.management.common.ApiException;

@RestController
public class PaymentCallbackController {

	private final PaymentProviderService paymentProviderService;
	private final BookingService bookingService;

	public PaymentCallbackController(
			PaymentProviderService paymentProviderService, BookingService bookingService) {
		this.paymentProviderService = paymentProviderService;
		this.bookingService = bookingService;
	}

	@PostMapping("/api/payments/momo/ipn")
	public ResponseEntity<Map<String, Object>> momoIpn(@RequestBody Map<String, Object> payload) {
		var notification = paymentProviderService.verifyMomoNotification(payload);
		bookingService.confirmProviderPayment(notification);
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
		bookingService.confirmProviderPayment(notification);
		return Map.of("return_code", 1, "return_message", "success");
	}

	@PostMapping("/api/payments/sepay/webhook")
	public Map<String, Object> sepayWebhook(
			@RequestHeader(value = "Authorization", required = false) String authorization,
			@RequestBody Map<String, Object> payload) {
		var notification = paymentProviderService.verifySepayWebhook(authorization, payload);
		notification.ifPresent(bookingService::confirmProviderPayment);
		return Map.of("success", true);
	}
}
