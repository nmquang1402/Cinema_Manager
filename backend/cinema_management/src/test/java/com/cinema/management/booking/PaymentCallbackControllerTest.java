package com.cinema.management.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

import tools.jackson.databind.ObjectMapper;

class PaymentCallbackControllerTest {

	@Test
	void momoIpnAcknowledgesWithSuccessJson() {
		PaymentProviderService provider = new PaymentProviderService(
				new ObjectMapper(), RestClient.builder(), "https://cinema.example",
				"partner", "access", "secret", "12345", "key1", "key2") {
			@Override
			public PaymentProviderService.ProviderNotification verifyMomoNotification(Map<String, Object> request) {
				return new PaymentProviderService.ProviderNotification("MOMO", "LM-1", 100000, "123", true);
			}
		};
		BookingService booking = new BookingService(null, provider, true) {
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
}
