package com.cinema.management.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

import com.cinema.management.booking.payment.BookingPaymentService;
import com.cinema.management.booking.payment.PaymentCallbackController;
import com.cinema.management.booking.payment.provider.PaymentProviderService;

import tools.jackson.databind.ObjectMapper;

class PaymentCallbackControllerTest {

	@Test
	void momoIpnAcknowledgesWithSuccessJson() {
		PaymentProviderService provider = new PaymentProviderService(
				new ObjectMapper(), RestClient.builder(), "https://cinema.example",
				"partner", "access", "secret", "12345", "key1", "key2",
				"", "", "", "",
				"https://test-payment.momo.vn/v2/gateway/api/create",
				"https://test-payment.momo.vn/v2/gateway/api/query",
				"https://sb-openapi.zalopay.vn/v2/create",
				"https://sb-openapi.zalopay.vn/v2/query") {
			@Override
			public PaymentProviderService.ProviderNotification verifyMomoNotification(Map<String, Object> request) {
				return new PaymentProviderService.ProviderNotification("MOMO", "LM-1", 100000, "123", true);
			}
		};
		BookingPaymentService booking = new BookingPaymentService(null, provider, null, null, null, true) {
			@Override
			public Map<String, Object> confirmProviderPayment(PaymentProviderService.ProviderNotification notification) {
				return Map.of();
			}
		};
		PaymentCallbackController controller = new PaymentCallbackController(provider, booking);

		ResponseEntity<?> response = controller.momoIpn(Map.of());

		assertEquals(200, response.getStatusCode().value());
		assertEquals(0, ((Map<?, ?>) response.getBody()).get("resultCode"));
	}

	@Test
	void sepayWebhookConfirmsPaymentAndAcknowledgesWithSuccessJson() {
		PaymentProviderService provider = new PaymentProviderService(
				new ObjectMapper(), RestClient.builder(), "https://cinema.example",
				"partner", "access", "secret", "12345", "key1", "key2",
				"Vietcombank", "1017588888", "NGUYEN VAN A", "sepay-key",
				"https://test-payment.momo.vn/v2/gateway/api/create",
				"https://test-payment.momo.vn/v2/gateway/api/query",
				"https://sb-openapi.zalopay.vn/v2/create",
				"https://sb-openapi.zalopay.vn/v2/query") {
			@Override
			public java.util.Optional<ProviderNotification> verifySepayWebhook(
					String authorization, Map<String, Object> payload) {
				return java.util.Optional.of(
						new ProviderNotification("SEPAY", "SP12ABCDEF123", 100000, "FT1", true));
			}
		};
		java.util.List<PaymentProviderService.ProviderNotification> confirmed = new java.util.ArrayList<>();
		BookingPaymentService booking = new BookingPaymentService(null, provider, null, null, null, true) {
			@Override
			public Map<String, Object> confirmProviderPayment(PaymentProviderService.ProviderNotification notification) {
				confirmed.add(notification);
				return Map.of();
			}
		};
		PaymentCallbackController controller = new PaymentCallbackController(provider, booking);

		Map<String, Object> response = controller.sepayWebhook("Apikey sepay-key", Map.of());

		assertEquals(true, response.get("success"));
		assertEquals(1, confirmed.size());
		assertEquals("SP12ABCDEF123", confirmed.getFirst().orderId());
	}

	@Test
	void sepayWebhookAcceptsFormEncodedPayload() {
		PaymentProviderService provider = new PaymentProviderService(
				new ObjectMapper(), RestClient.builder(), "https://cinema.example",
				"partner", "access", "secret", "12345", "key1", "key2",
				"Vietcombank", "1017588888", "NGUYEN VAN A", "sepay-key",
				"https://test-payment.momo.vn/v2/gateway/api/create",
				"https://test-payment.momo.vn/v2/gateway/api/query",
				"https://sb-openapi.zalopay.vn/v2/create",
				"https://sb-openapi.zalopay.vn/v2/query") {
			@Override
			public java.util.Optional<ProviderNotification> verifySepayWebhook(
					String authorization, Map<String, Object> payload) {
				assertEquals("in", payload.get("transferType"));
				return java.util.Optional.of(
						new ProviderNotification("SEPAY", "SP12ABCDEF123", 100000, "FT1", true));
			}
		};
		java.util.List<PaymentProviderService.ProviderNotification> confirmed = new java.util.ArrayList<>();
		BookingPaymentService booking = new BookingPaymentService(null, provider, null, null, null, true) {
			@Override
			public Map<String, Object> confirmProviderPayment(PaymentProviderService.ProviderNotification notification) {
				confirmed.add(notification);
				return Map.of();
			}
		};
		PaymentCallbackController controller = new PaymentCallbackController(provider, booking);

		Map<String, Object> response = controller.sepayWebhookForm(
				"Apikey sepay-key", Map.of("transferType", "in", "transferAmount", "100000"));

		assertEquals(true, response.get("success"));
		assertEquals(1, confirmed.size());
	}
}
