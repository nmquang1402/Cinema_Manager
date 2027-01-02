package com.cinema.management.booking.payment.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.cinema.management.common.ApiException;
import tools.jackson.databind.ObjectMapper;

class PaymentProviderServiceTest {

	private PaymentProviderService service;
	private MockRestServiceServer mockServer;

	@BeforeEach
	void setUp() {
		RestClient.Builder builder = RestClient.builder();
		mockServer = MockRestServiceServer.bindTo(builder).build();
		service = new PaymentProviderService(
				new ObjectMapper(),
				builder,
				"https://cinema.example",
				"partner",
				"access",
				"momo-secret",
				"12345",
				"zalopay-key1",
				"zalopay-key2",
				"Vietcombank",
				"1017588888",
				"NGUYEN VAN A",
				"sepay-webhook-key",
				"https://test-payment.momo.vn/v2/gateway/api/create",
				"https://test-payment.momo.vn/v2/gateway/api/query",
				"https://sb-openapi.zalopay.vn/v2/create",
				"https://sb-openapi.zalopay.vn/v2/query");
	}

	@Test
	void createsMomoQrPayloadAndCheckoutUrlSeparately() {
		mockServer.expect(requestTo("https://test-payment.momo.vn/v2/gateway/api/create"))
				.andExpect(request -> assertTrue(
						String.valueOf(request.getHeaders().getFirst("User-Agent")).startsWith("Mozilla/5.0")))
				.andRespond(withSuccess("""
						{"resultCode":0,"qrCodeUrl":"000201010212-MOMO-QR","payUrl":"https://pay.momo.vn/order/1"}
						""", MediaType.APPLICATION_JSON));

		Map<String, Object> payment = service.createPayment("MOMO", "LM-1-ABC", "LM-1", 120000, 7);

		assertEquals("000201010212-MOMO-QR", payment.get("qrPayload"));
		assertEquals("https://pay.momo.vn/order/1", payment.get("checkoutUrl"));
		assertEquals("", payment.get("qrImageUrl"));
		mockServer.verify();
	}

	@Test
	void usesSandboxEndpointsWhenEndpointsAreNotOverridden() {
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		server.expect(requestTo("https://test-payment.momo.vn/v2/gateway/api/create"))
				.andExpect(request -> assertTrue(
						String.valueOf(request.getHeaders().getFirst("User-Agent")).startsWith("Mozilla/5.0")))
				.andRespond(withSuccess("""
						{"resultCode":0,"qrCodeUrl":"000201010212-MOMO-QR","payUrl":"https://pay.momo.vn/order/prod"}
						""", MediaType.APPLICATION_JSON));
		PaymentProviderService sandbox = new PaymentProviderService(
				new ObjectMapper(), builder, "https://cinema.example",
				"partner", "access", "secret", "12345", "key1", "key2",
				"", "", "", "", "", "", "", "");

		Map<String, Object> payment = sandbox.createPayment("MOMO", "LM-1-PROD", "LM-1", 120000, 7);

		assertEquals("000201010212-MOMO-QR", payment.get("qrPayload"));
		assertEquals("https://pay.momo.vn/order/prod", payment.get("checkoutUrl"));
		server.verify();
	}

	@Test
	void usesZaloPayQrCodeAndOrderUrlSeparately() {
		mockServer.expect(requestTo("https://sb-openapi.zalopay.vn/v2/create"))
				.andRespond(withSuccess("""
						{"return_code":1,"return_message":"Success","qr_code":"ZALOPAY-QR-PAYLOAD","order_url":"https://q.zalopay.vn/order/2"}
						""", MediaType.APPLICATION_JSON));

		Map<String, Object> payment = service.createPayment("ZALOPAY", "260101_1_ABC", "LM-1", 150000, 7);

		assertEquals("ZALOPAY-QR-PAYLOAD", payment.get("qrPayload"));
		assertEquals("https://q.zalopay.vn/order/2", payment.get("checkoutUrl"));
		assertEquals("", payment.get("qrImageUrl"));
		mockServer.verify();
	}

	@Test
	void treatsQrPaymentUrlAsPayloadNotAsImage() {
		mockServer.expect(requestTo("https://test-payment.momo.vn/v2/gateway/api/create"))
				.andRespond(withSuccess("""
						{"resultCode":0,"qrCodeUrl":"https://qr.example/pay?token=abc","payUrl":"https://pay.momo.vn/order/2"}
						""", MediaType.APPLICATION_JSON));

		Map<String, Object> payment = service.createPayment("MOMO", "LM-1-URL", "LM-1", 120000, 7);

		assertEquals("https://qr.example/pay?token=abc", payment.get("qrPayload"));
		assertEquals("", payment.get("qrImageUrl"));
		mockServer.verify();
	}

	@Test
	void rejectsHtmlAsQrPayloadAndFallsBackToCheckoutUrl() {
		mockServer.expect(requestTo("https://test-payment.momo.vn/v2/gateway/api/create"))
				.andRespond(withSuccess("""
						{"resultCode":0,"qrCodeUrl":"<html><body>payment page</body></html>","payUrl":"https://pay.momo.vn/order/3"}
						""", MediaType.APPLICATION_JSON));

		Map<String, Object> payment = service.createPayment("MOMO", "LM-1-DEF", "LM-1", 120000, 7);

		assertEquals("https://pay.momo.vn/order/3", payment.get("qrPayload"));
		assertEquals("https://pay.momo.vn/order/3", payment.get("checkoutUrl"));
		assertEquals("", payment.get("qrImageUrl"));
		assertTrue(!payment.get("qrPayload").toString().contains("<html"));
		mockServer.verify();
	}

	@Test
	void rejectsHtmlWhenNoCheckoutUrlIsAvailable() {
		mockServer.expect(requestTo("https://test-payment.momo.vn/v2/gateway/api/create"))
				.andRespond(withSuccess("""
						{"resultCode":0,"qrCodeUrl":"<html><body>payment page</body></html>","payUrl":""}
						""", MediaType.APPLICATION_JSON));

		assertThrows(ApiException.class,
				() -> service.createPayment("MOMO", "LM-1-GHI", "LM-1", 120000, 7));
		mockServer.verify();
	}

	@Test
	void createsExpectedHmacSha256Signature() {
		assertEquals(
				"f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8",
				PaymentProviderService.hmacSha256(
						"key", "The quick brown fox jumps over the lazy dog"));
	}

	@Test
	void verifiesZaloPayCallbackWithSuccessStatus() {
		String data = """
				{"app_id":12345,"app_trans_id":"260101_12_ABC","amount":150000,"zp_trans_id":987654,"status":1}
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
	void marksZaloPayCallbackWithFailedStatusAsUnsuccessful() {
		String data = """
				{"app_id":12345,"app_trans_id":"260101_12_ABC","amount":150000,"zp_trans_id":987654,"status":0}
				""".trim();
		String signature = PaymentProviderService.hmacSha256("zalopay-key2", data);

		var notification = service.verifyZaloPayNotification(data, signature);

		assertEquals("ZALOPAY", notification.provider());
		assertEquals("260101_12_ABC", notification.orderId());
		assertTrue(!notification.successful());
	}

	@Test
	void keepsZaloPayQueryPendingWhileProviderIsProcessing() {
		mockServer.expect(requestTo("https://sb-openapi.zalopay.vn/v2/query"))
				.andRespond(withSuccess("""
						{"return_code":3,"return_message":"Giao dịch chưa được thực hiện","sub_return_code":0,"amount":0,"zp_trans_id":0,"is_processing":true}
						""", MediaType.APPLICATION_JSON));

		assertTrue(service.queryPaymentStatus("ZALOPAY", "260101_12_ABC").isEmpty());
		mockServer.verify();
	}

	@Test
	void marksZaloPayQueryFailedWhenProviderReportsFailedPayment() {
		mockServer.expect(requestTo("https://sb-openapi.zalopay.vn/v2/query"))
				.andRespond(withSuccess("""
						{"return_code":2,"return_message":"Giao dịch thất bại","sub_return_code":-49,"amount":150000,"zp_trans_id":987654}
						""", MediaType.APPLICATION_JSON));

		var notification = service.queryPaymentStatus("ZALOPAY", "260101_12_ABC");

		assertTrue(notification.isPresent());
		assertTrue(!notification.get().successful());
		mockServer.verify();
	}

	@Test
	void keepsZaloPayQueryPendingWhenOrderDoesNotExistYet() {
		mockServer.expect(requestTo("https://sb-openapi.zalopay.vn/v2/query"))
				.andRespond(withSuccess("""
						{"return_code":2,"return_message":"Giao dịch thất bại","sub_return_code":-101,"sub_return_message":"Đơn hàng không tồn tại","amount":0,"zp_trans_id":0}
						""", MediaType.APPLICATION_JSON));

		assertTrue(service.queryPaymentStatus("ZALOPAY", "260101_12_ABC").isEmpty());
		mockServer.verify();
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

	@Test
	void createsSepayVietQrImageWithAmountAndPaymentCode() {
		Map<String, Object> payment = service.createPayment("SEPAY", "SP12ABCDEF123", "LM-1", 120000, 7);

		assertEquals("", payment.get("qrPayload"));
		assertEquals("", payment.get("checkoutUrl"));
		assertEquals(
				"https://vietqr.app/img?acc=1017588888&bank=Vietcombank&amount=120000"
						+ "&des=SP12ABCDEF123&template=compact",
				payment.get("qrImageUrl"));
	}

	@Test
	void rejectsSepayPaymentWhenConfigurationIsMissing() {
		PaymentProviderService unconfigured = new PaymentProviderService(
				new ObjectMapper(), RestClient.builder(), "https://cinema.example",
				"partner", "access", "secret", "12345", "key1", "key2",
				"", "", "", "",
				"https://test-payment.momo.vn/v2/gateway/api/create",
				"https://test-payment.momo.vn/v2/gateway/api/query",
				"https://sb-openapi.zalopay.vn/v2/create",
				"https://sb-openapi.zalopay.vn/v2/query");

		ApiException exception = assertThrows(ApiException.class,
				() -> unconfigured.createPayment("SEPAY", "SP12ABCDEF123", "LM-1", 120000, 7));

		assertEquals(503, exception.getStatus().value());
	}

	@Test
	void verifiesSepayWebhookWithApiKeyAndExtractsPaymentCode() {
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("id", 92704);
		payload.put("gateway", "Vietcombank");
		payload.put("transferType", "in");
		payload.put("transferAmount", 120000);
		payload.put("content", "sp12abcdef123 chuyen tien");
		payload.put("code", "SEVN63DC8E5C");
		payload.put("referenceCode", "FT24012345678");

		var notification = service.verifySepayWebhook("Apikey sepay-webhook-key", payload);

		assertTrue(notification.isPresent());
		assertEquals("SEPAY", notification.get().provider());
		assertEquals("SP12ABCDEF123", notification.get().orderId());
		assertEquals(120000, notification.get().amount());
		assertEquals("FT24012345678", notification.get().providerTransactionId());
		assertTrue(notification.get().successful());
	}

	@Test
	void verifiesSepayWebhookFallingBackToCodeField() {
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("id", 92705);
		payload.put("transferType", "in");
		payload.put("transferAmount", 90000);
		payload.put("content", "chuyen tien");
		payload.put("code", "SP12ABCDEF123");
		payload.put("referenceCode", "");

		var notification = service.verifySepayWebhook("Apikey sepay-webhook-key", payload);

		assertTrue(notification.isPresent());
		assertEquals("SP12ABCDEF123", notification.get().orderId());
		assertEquals("92705", notification.get().providerTransactionId());
	}

	@Test
	void ignoresSepayOutgoingTransferAndContentWithoutPaymentCode() {
		Map<String, Object> outgoing = new LinkedHashMap<>();
		outgoing.put("transferType", "out");
		outgoing.put("transferAmount", 120000);
		outgoing.put("content", "SP12ABCDEF123");
		Map<String, Object> unrelated = new LinkedHashMap<>();
		unrelated.put("transferType", "in");
		unrelated.put("transferAmount", 120000);
		unrelated.put("content", "tien an sang");

		assertTrue(service.verifySepayWebhook("Apikey sepay-webhook-key", outgoing).isEmpty());
		assertTrue(service.verifySepayWebhook("Apikey sepay-webhook-key", unrelated).isEmpty());
	}

	@Test
	void rejectsSepayWebhookWithInvalidApiKey() {
		ApiException exception = assertThrows(ApiException.class,
				() -> service.verifySepayWebhook("Apikey wrong-key", Map.of("transferType", "in")));

		assertEquals(401, exception.getStatus().value());
	}
}
