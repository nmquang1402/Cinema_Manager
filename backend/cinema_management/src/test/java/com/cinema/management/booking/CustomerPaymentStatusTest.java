package com.cinema.management.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.web.client.RestClient;

import com.cinema.management.booking.counter.CounterSaleQuery;
import com.cinema.management.booking.expiry.BookingExpiryService;
import com.cinema.management.booking.payment.BookingPaymentService;
import com.cinema.management.booking.payment.provider.PaymentProviderService;
import com.cinema.management.booking.shift.ShiftService;
import com.cinema.management.booking.ticket.TicketIssuer;

import tools.jackson.databind.ObjectMapper;

class CustomerPaymentStatusTest {

	private static final long USER_ID = 85001;
	private static final long BOOKING_ID = 85002;
	private static final long PAYMENT_ID = 85003;

	private JdbcTemplate jdbcTemplate;

	@BeforeEach
	void setUp() {
		DriverManagerDataSource dataSource = new DriverManagerDataSource(
				"jdbc:h2:mem:customer_payment_status_test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
				"sa", "");
		jdbcTemplate = new JdbcTemplate(dataSource);
		jdbcTemplate.execute("DROP ALL OBJECTS");
		jdbcTemplate.execute("CREATE TABLE bookings (id BIGINT PRIMARY KEY, user_id BIGINT)");
		jdbcTemplate.execute("""
				CREATE TABLE payment_transactions (
					id BIGINT PRIMARY KEY, booking_id BIGINT, provider VARCHAR(16),
					transaction_type VARCHAR(16), provider_transaction_code VARCHAR(120),
					amount_vnd BIGINT, status VARCHAR(16), qr_code_url VARCHAR(2048),
					checkout_url VARCHAR(2048), qr_image_url VARCHAR(2048), created_at TIMESTAMP
				)
				""");
		jdbcTemplate.update("INSERT INTO bookings (id, user_id) VALUES (?, ?)", BOOKING_ID, USER_ID);
		jdbcTemplate.update("""
				INSERT INTO payment_transactions
					(id, booking_id, provider, transaction_type, provider_transaction_code,
						amount_vnd, status, qr_code_url, checkout_url, qr_image_url, created_at)
				VALUES (?, ?, 'MOMO', 'PAYMENT', 'LM-85002-CODE', 100000, 'PENDING',
					'QR-PAYLOAD', 'https://pay.example/order', 'https://img.example/qr.png', CURRENT_TIMESTAMP)
				""", PAYMENT_ID, BOOKING_ID);
	}

	@Test
	void returnsQrAndCheckoutDetailsForCustomerPaymentStatus() {
		PaymentProviderService provider = new PaymentProviderService(
				new ObjectMapper(), RestClient.builder(), "https://cinema.example",
				"partner", "access", "secret", "12345", "key1", "key2",
				"", "", "", "",
				"https://test-payment.momo.vn/v2/gateway/api/create",
				"https://test-payment.momo.vn/v2/gateway/api/query",
				"https://sb-openapi.zalopay.vn/v2/create",
				"https://sb-openapi.zalopay.vn/v2/query") {
			@Override
			public Optional<PaymentProviderService.ProviderNotification> queryPaymentStatus(
					String provider, String orderId) {
				return Optional.empty();
			}
		};
		CounterSaleQuery counterSaleQuery = new CounterSaleQuery(jdbcTemplate, new ShiftService(jdbcTemplate));
		BookingPaymentService service = new BookingPaymentService(
				jdbcTemplate, provider, counterSaleQuery,
				new BookingExpiryService(jdbcTemplate), new TicketIssuer(jdbcTemplate), true);

		Map<String, Object> payment = service.paymentStatus(USER_ID, PAYMENT_ID);

		assertEquals("QR-PAYLOAD", payment.get("qr_payload"));
		assertEquals("https://pay.example/order", payment.get("checkout_url"));
		assertEquals("https://img.example/qr.png", payment.get("qr_image_url"));
	}
}
