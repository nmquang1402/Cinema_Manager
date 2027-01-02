package com.cinema.management.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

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

class CounterSalePaymentStatusTest {

	private static final long STAFF_ID = 84001;
	private static final long BOOKING_ID = 84002;
	private static final long PAYMENT_ID = 84003;

	private JdbcTemplate jdbcTemplate;

	@BeforeEach
	void setUp() {
		DriverManagerDataSource dataSource = new DriverManagerDataSource(
				"jdbc:h2:mem:counter_sale_status_test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
				"sa", "");
		jdbcTemplate = new JdbcTemplate(dataSource);
		jdbcTemplate.execute("DROP ALL OBJECTS");
		jdbcTemplate.execute("CREATE TABLE cinemas (id BIGINT PRIMARY KEY)");
		jdbcTemplate.execute("CREATE TABLE auditoriums (id BIGINT PRIMARY KEY, cinema_id BIGINT)");
		jdbcTemplate.execute("CREATE TABLE showtimes (id BIGINT PRIMARY KEY, auditorium_id BIGINT)");
		jdbcTemplate.execute("""
				CREATE TABLE bookings (
					id BIGINT PRIMARY KEY, booking_code VARCHAR(40), showtime_id BIGINT,
					status VARCHAR(32), total_amount_vnd BIGINT, expires_at TIMESTAMP,
					buyer_name VARCHAR(100), buyer_phone VARCHAR(20), sales_channel VARCHAR(16),
					sold_by_staff_user_id BIGINT
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE payment_transactions (
					id BIGINT PRIMARY KEY, booking_id BIGINT, provider VARCHAR(16),
					transaction_type VARCHAR(16), provider_transaction_code VARCHAR(120),
					amount_vnd BIGINT, status VARCHAR(16), qr_code_url VARCHAR(2048),
					checkout_url VARCHAR(2048), qr_image_url VARCHAR(2048), created_at TIMESTAMP
				)
				""");
		jdbcTemplate.update("INSERT INTO cinemas (id) VALUES (5)");
		jdbcTemplate.update("INSERT INTO auditoriums (id, cinema_id) VALUES (6, 5)");
		jdbcTemplate.update("INSERT INTO showtimes (id, auditorium_id) VALUES (7, 6)");
		jdbcTemplate.update("""
				INSERT INTO bookings
					(id, booking_code, showtime_id, status, total_amount_vnd, expires_at,
						buyer_name, buyer_phone, sales_channel, sold_by_staff_user_id)
				VALUES (?, 'LM-84002', 7, 'PENDING', 100000, ?, 'Khach', '0900000000', 'COUNTER', ?)
				""", BOOKING_ID, Timestamp.valueOf(LocalDateTime.now(ZoneOffset.UTC).plusMinutes(10)), STAFF_ID);
		jdbcTemplate.update("""
				INSERT INTO payment_transactions
					(id, booking_id, provider, transaction_type, provider_transaction_code,
						amount_vnd, status, qr_code_url, checkout_url, qr_image_url, created_at)
				VALUES (?, ?, 'MOMO', 'PAYMENT', 'LM-84002-CODE', 100000, 'PENDING',
					'QR', 'https://pay.example/order', '', CURRENT_TIMESTAMP)
				""", PAYMENT_ID, BOOKING_ID);
	}

	@Test
	void keepsCounterSalePaymentPendingWhenProviderQueryFails() {
		AtomicBoolean queried = new AtomicBoolean();
		PaymentProviderService unavailableProvider = new PaymentProviderService(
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
				queried.set(true);
				throw new IllegalStateException("sandbox unavailable");
			}
		};
		CounterSaleQuery counterSaleQuery = new CounterSaleQuery(jdbcTemplate, new ShiftService(jdbcTemplate));
		BookingPaymentService service = new BookingPaymentService(
				jdbcTemplate, unavailableProvider, counterSaleQuery,
				new BookingExpiryService(jdbcTemplate), new TicketIssuer(jdbcTemplate), true);

		Map<String, Object> result = service.counterSalePaymentStatus(STAFF_ID, BOOKING_ID, PAYMENT_ID);

		assertTrue(queried.get());
		assertEquals("PENDING", result.get("status"));
	}
}
