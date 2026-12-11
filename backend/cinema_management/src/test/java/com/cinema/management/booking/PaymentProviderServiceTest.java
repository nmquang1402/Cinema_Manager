package com.cinema.management.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.cinema.management.common.ApiException;
import tools.jackson.databind.ObjectMapper;

class PaymentProviderServiceTest {

	private final PaymentProviderService service = new PaymentProviderService(
			new ObjectMapper(),
			"https://cinema.example",
			"partner",
			"access",
			"momo-secret",
			"12345",
			"zalopay-key1",
			"zalopay-key2");

	@Test
	void createsExpectedHmacSha256Signature() {
		assertEquals(
				"f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8",
				PaymentProviderService.hmacSha256(
						"key", "The quick brown fox jumps over the lazy dog"));
	}

	@Test
	void verifiesZaloPayCallbackWithoutStatusField() {
		String data = """
				{"app_id":12345,"app_trans_id":"260101_12_ABC","amount":150000,"zp_trans_id":987654}
				""".trim();
		String signature = PaymentProviderService.hmacSha256("zalopay-key2", data);

		var notification = service.verifyZaloPayNotification(data, signature);

		assertEquals("ZALOPAY", notification.provider());
		assertEquals("260101_12_ABC", notification.orderId());
		assertEquals(150000, notification.amount());
		assertEquals("987654", notification.providerTransactionId());
		assertTrue(notification.successful());
	}

	@Test
	void rejectsZaloPayCallbackWithInvalidSignature() {
		assertThrows(ApiException.class, () -> service.verifyZaloPayNotification(
				"{\"app_id\":12345,\"app_trans_id\":\"260101_12_ABC\",\"amount\":150000}",
				"invalid"));
	}

	@Test
	void verifiesMomoIpnNotification() {
		String rawSignature = String.join("&",
				"accessKey=access",
				"amount=120000",
				"extraData=",
				"message=Successful.",
				"orderId=LM-1-ABC",
				"orderInfo=Thanh toan don ve LM-1",
				"orderType=momo_wallet",
				"partnerCode=partner",
				"payType=qr",
				"requestId=LM-1-ABC",
				"responseTime=1700000000000",
				"resultCode=0",
				"transId=400012345");
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("partnerCode", "partner");
		payload.put("orderId", "LM-1-ABC");
		payload.put("requestId", "LM-1-ABC");
		payload.put("amount", 120000);
		payload.put("orderInfo", "Thanh toan don ve LM-1");
		payload.put("orderType", "momo_wallet");
		payload.put("transId", 400012345);
		payload.put("resultCode", 0);
		payload.put("message", "Successful.");
		payload.put("payType", "qr");
		payload.put("responseTime", 1700000000000L);
		payload.put("extraData", "");
		payload.put("signature", PaymentProviderService.hmacSha256("momo-secret", rawSignature));

		var notification = service.verifyMomoNotification(payload);

		assertEquals("MOMO", notification.provider());
		assertEquals("LM-1-ABC", notification.orderId());
		assertEquals(120000, notification.amount());
		assertEquals("400012345", notification.providerTransactionId());
		assertTrue(notification.successful());
	}
}
