package com.cinema.management.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import com.cinema.management.booking.counter.CounterSaleService;
import com.cinema.management.booking.customer.CustomerBookingService;
import com.cinema.management.booking.payment.BookingPaymentService;
import com.cinema.management.booking.payment.provider.PaymentProviderService;
import com.cinema.management.common.ApiException;
import com.cinema.management.common.CinemaDtos.BookingRequest;
import com.cinema.management.common.CinemaDtos.CounterSaleRequest;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
		"spring.datasource.url=jdbc:h2:mem:cinema_test_booking_payment_flow;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
		"app.payment.sepay.bank-code=Vietcombank",
		"app.payment.sepay.account-number=1017588888",
		"app.payment.sepay.account-holder=NGUYEN VAN A"
})
class BookingPaymentFlowIntegrationTest {

	private static final long CINEMA_ID = 1;
	private static final long AUDITORIUM_ID = 1;
	private static final long MOVIE_ID = 1;
	private static final long SHOWTIME_ID = 1;
	private static final long REGULAR_SEAT_ID = 101;
	private static final long VIP_SEAT_ID = 102;
	private static final long REGULAR_SHOWTIME_SEAT_ID = 201;
	private static final long VIP_SHOWTIME_SEAT_ID = 202;
	private static final long STAFF_USER_ID = 501;
	private static final long CUSTOMER_ID = 9001;

	@Autowired
	private CustomerBookingService customerBookingService;

	@Autowired
	private CounterSaleService counterSaleService;

	@Autowired
	private BookingPaymentService bookingPaymentService;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@BeforeEach
	void setUp() {
		createTables();
		clearData();
		seedData();
	}

	@Test
	void confirmCounterSaleCashIssuesTicketsAndIsIdempotent() {
		long bookingId = createCounterSale(List.of(REGULAR_SEAT_ID));

		Map<String, Object> result = counterSaleService.confirmCounterSaleCash(STAFF_USER_ID, bookingId);

		assertEquals("BOOKED", result.get("status"));
		assertEquals(bookingId, ((Number) result.get("bookingId")).longValue());
		List<Map<String, Object>> tickets = (List<Map<String, Object>>) result.get("tickets");
		assertEquals(1, tickets.size());
		String ticketCode = String.valueOf(tickets.getFirst().get("ticket_code"));
		assertTrue(ticketCode.matches("TK-[0-9A-F]{20}"), ticketCode);
		assertEquals("BOOKED", jdbcTemplate.queryForObject(
				"SELECT status FROM bookings WHERE id = ?", String.class, bookingId));
		assertNull(jdbcTemplate.queryForObject(
				"SELECT expires_at FROM bookings WHERE id = ?", Timestamp.class, bookingId));
		assertEquals("BOOKED", jdbcTemplate.queryForObject(
				"SELECT status FROM showtime_seats WHERE id = ?", String.class, REGULAR_SHOWTIME_SEAT_ID));
		assertNull(jdbcTemplate.queryForObject(
				"SELECT hold_expires_at FROM showtime_seats WHERE id = ?", Timestamp.class, REGULAR_SHOWTIME_SEAT_ID));
		assertEquals("OTHER", jdbcTemplate.queryForObject(
				"SELECT provider FROM payment_transactions WHERE booking_id = ?", String.class, bookingId));
		assertEquals("COUNTER-CASH-" + bookingId, jdbcTemplate.queryForObject(
				"SELECT provider_transaction_code FROM payment_transactions WHERE booking_id = ?",
				String.class, bookingId));
		assertEquals("SUCCESS", jdbcTemplate.queryForObject(
				"SELECT status FROM payment_transactions WHERE booking_id = ?", String.class, bookingId));
		assertNull(jdbcTemplate.queryForObject("""
				SELECT current_owner_id FROM tickets
				WHERE booking_seat_id IN (SELECT id FROM booking_seats WHERE booking_id = ?)
				""", Long.class, bookingId));

		Map<String, Object> repeated = counterSaleService.confirmCounterSaleCash(STAFF_USER_ID, bookingId);

		assertEquals("BOOKED", repeated.get("status"));
		assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM tickets", Integer.class));
	}

	@Test
	void createCounterSalePaymentCreatesPendingSepayTransactionAndBlocksCash() {
		long bookingId = createCounterSale(List.of(REGULAR_SEAT_ID));

		ApiException invalidProvider = assertThrows(ApiException.class, () ->
				bookingPaymentService.createCounterSalePayment(STAFF_USER_ID, bookingId, "MOMO"));
		assertEquals(400, invalidProvider.getStatus().value());

		Map<String, Object> payment = bookingPaymentService.createCounterSalePayment(
				STAFF_USER_ID, bookingId, "SEPAY");

		assertEquals("PENDING", payment.get("status"));
		assertEquals("SEPAY", payment.get("provider"));
		assertEquals("", payment.get("qr_payload"));
		assertEquals("", payment.get("checkout_url"));
		assertTrue(String.valueOf(payment.get("qr_image_url")).startsWith("https://vietqr.app/img?"));
		assertEquals("SEPAY", jdbcTemplate.queryForObject(
				"SELECT provider FROM payment_transactions WHERE booking_id = ?", String.class, bookingId));
		assertEquals("PENDING", jdbcTemplate.queryForObject(
				"SELECT status FROM payment_transactions WHERE booking_id = ?", String.class, bookingId));
		assertEquals(100000L, jdbcTemplate.queryForObject(
				"SELECT amount_vnd FROM payment_transactions WHERE booking_id = ?", Long.class, bookingId));

		ApiException blocked = assertThrows(ApiException.class, () ->
				counterSaleService.confirmCounterSaleCash(STAFF_USER_ID, bookingId));

		assertEquals(409, blocked.getStatus().value());
		assertTrue(blocked.getMessage().contains("giao dịch QR"), blocked.getMessage());
	}

	@Test
	void confirmProviderPaymentIssuesTicketsForCounterSale() {
		long bookingId = createCounterSale(List.of(REGULAR_SEAT_ID));
		bookingPaymentService.createCounterSalePayment(STAFF_USER_ID, bookingId, "SEPAY");
		String code = jdbcTemplate.queryForObject(
				"SELECT provider_transaction_code FROM payment_transactions WHERE booking_id = ?",
				String.class, bookingId);
		long amount = jdbcTemplate.queryForObject(
				"SELECT amount_vnd FROM payment_transactions WHERE booking_id = ?", Long.class, bookingId);
		PaymentProviderService.ProviderNotification notification = new PaymentProviderService.ProviderNotification(
				"SEPAY", code, amount, "FT-1", true);

		Map<String, Object> result = bookingPaymentService.confirmProviderPayment(notification);

		assertEquals("SUCCESS", result.get("status"));
		assertEquals("BOOKED", jdbcTemplate.queryForObject(
				"SELECT status FROM bookings WHERE id = ?", String.class, bookingId));
		assertNull(jdbcTemplate.queryForObject(
				"SELECT expires_at FROM bookings WHERE id = ?", Timestamp.class, bookingId));
		assertEquals("BOOKED", jdbcTemplate.queryForObject(
				"SELECT status FROM showtime_seats WHERE id = ?", String.class, REGULAR_SHOWTIME_SEAT_ID));
		assertNull(jdbcTemplate.queryForObject(
				"SELECT hold_expires_at FROM showtime_seats WHERE id = ?", Timestamp.class, REGULAR_SHOWTIME_SEAT_ID));
		assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM tickets", Integer.class));
		assertNull(jdbcTemplate.queryForObject("SELECT current_owner_id FROM tickets", Long.class));

		Map<String, Object> repeated = bookingPaymentService.confirmProviderPayment(notification);

		assertEquals("SUCCESS", repeated.get("status"));
		assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM tickets", Integer.class));
	}

	@Test
	void confirmProviderPaymentCancelsExpiredBookingAndReleasesSeats() {
		Map<String, Object> booking = customerBookingService.createBooking(
				CUSTOMER_ID, new BookingRequest(SHOWTIME_ID, List.of(REGULAR_SEAT_ID)));
		long bookingId = ((Number) booking.get("id")).longValue();
		bookingPaymentService.createBookingPayment(CUSTOMER_ID, bookingId, "SEPAY");
		String code = jdbcTemplate.queryForObject(
				"SELECT provider_transaction_code FROM payment_transactions WHERE booking_id = ?",
				String.class, bookingId);
		long amount = jdbcTemplate.queryForObject(
				"SELECT amount_vnd FROM payment_transactions WHERE booking_id = ?", Long.class, bookingId);
		jdbcTemplate.update("UPDATE bookings SET expires_at = ? WHERE id = ?",
				Timestamp.valueOf(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1)), bookingId);

		Map<String, Object> result = bookingPaymentService.confirmProviderPayment(
				new PaymentProviderService.ProviderNotification("SEPAY", code, amount, "FT-2", true));

		assertEquals("CANCELLED", result.get("status"));
		assertEquals("EXPIRED", jdbcTemplate.queryForObject(
				"SELECT status FROM bookings WHERE id = ?", String.class, bookingId));
		assertNull(jdbcTemplate.queryForObject(
				"SELECT expires_at FROM bookings WHERE id = ?", Timestamp.class, bookingId));
		assertEquals("AVAILABLE", jdbcTemplate.queryForObject(
				"SELECT status FROM showtime_seats WHERE id = ?", String.class, REGULAR_SHOWTIME_SEAT_ID));
		assertNull(jdbcTemplate.queryForObject(
				"SELECT active_booking_id FROM showtime_seats WHERE id = ?", Long.class, REGULAR_SHOWTIME_SEAT_ID));
		assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM tickets", Integer.class));
	}

	@Test
	void confirmProviderPaymentCancelsCounterSaleWhenSeatsNoLongerHeld() {
		long bookingId = createCounterSale(List.of(REGULAR_SEAT_ID));
		bookingPaymentService.createCounterSalePayment(STAFF_USER_ID, bookingId, "SEPAY");
		String code = jdbcTemplate.queryForObject(
				"SELECT provider_transaction_code FROM payment_transactions WHERE booking_id = ?",
				String.class, bookingId);
		long amount = jdbcTemplate.queryForObject(
				"SELECT amount_vnd FROM payment_transactions WHERE booking_id = ?", Long.class, bookingId);
		jdbcTemplate.update("UPDATE showtime_seats SET hold_expires_at = ? WHERE id = ?",
				Timestamp.valueOf(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1)), REGULAR_SHOWTIME_SEAT_ID);

		Map<String, Object> result = bookingPaymentService.confirmProviderPayment(
				new PaymentProviderService.ProviderNotification("SEPAY", code, amount, "FT-3", true));

		assertEquals("CANCELLED", result.get("status"));
		assertEquals("EXPIRED", jdbcTemplate.queryForObject(
				"SELECT status FROM bookings WHERE id = ?", String.class, bookingId));
		assertEquals("AVAILABLE", jdbcTemplate.queryForObject(
				"SELECT status FROM showtime_seats WHERE id = ?", String.class, REGULAR_SHOWTIME_SEAT_ID));
		assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM tickets", Integer.class));
	}

	@Test
	void confirmProviderPaymentRollsBackWhenTicketIssuanceFails() {
		long bookingId = createCounterSale(List.of(REGULAR_SEAT_ID, VIP_SEAT_ID));
		bookingPaymentService.createCounterSalePayment(STAFF_USER_ID, bookingId, "SEPAY");
		String code = jdbcTemplate.queryForObject(
				"SELECT provider_transaction_code FROM payment_transactions WHERE booking_id = ?",
				String.class, bookingId);
		long amount = jdbcTemplate.queryForObject(
				"SELECT amount_vnd FROM payment_transactions WHERE booking_id = ?", Long.class, bookingId);
		List<Long> bookingSeatIds = jdbcTemplate.queryForList(
				"SELECT id FROM booking_seats WHERE booking_id = ? ORDER BY id", Long.class, bookingId);
		jdbcTemplate.update("""
				INSERT INTO tickets (ticket_code, booking_seat_id, current_owner_id)
				VALUES ('PRE-EXISTING', ?, NULL)
				""", bookingSeatIds.getLast());

		assertThrows(RuntimeException.class, () -> bookingPaymentService.confirmProviderPayment(
				new PaymentProviderService.ProviderNotification("SEPAY", code, amount, "FT-4", true)));

		assertEquals("PENDING", jdbcTemplate.queryForObject(
				"SELECT status FROM payment_transactions WHERE booking_id = ?", String.class, bookingId));
		assertEquals("PENDING", jdbcTemplate.queryForObject(
				"SELECT status FROM bookings WHERE id = ?", String.class, bookingId));
		assertEquals("HELD", jdbcTemplate.queryForObject(
				"SELECT status FROM showtime_seats WHERE id = ?", String.class, REGULAR_SHOWTIME_SEAT_ID));
		assertEquals("HELD", jdbcTemplate.queryForObject(
				"SELECT status FROM showtime_seats WHERE id = ?", String.class, VIP_SHOWTIME_SEAT_ID));
		assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM tickets", Integer.class));
		assertEquals("PRE-EXISTING", jdbcTemplate.queryForObject(
				"SELECT ticket_code FROM tickets", String.class));
	}

	private long createCounterSale(List<Long> seatIds) {
		Map<String, Object> sale = counterSaleService.createCounterSale(
				STAFF_USER_ID,
				new CounterSaleRequest(SHOWTIME_ID, seatIds, "Khach Le", "0909000111"));
		return ((Number) sale.get("bookingId")).longValue();
	}

	private void createTables() {
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS cinemas (
					id BIGINT PRIMARY KEY, name VARCHAR(150), address VARCHAR(500),
					phone VARCHAR(20), status VARCHAR(16)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS auditoriums (
					id BIGINT PRIMARY KEY, cinema_id BIGINT, name VARCHAR(80),
					seat_rows INT, seat_columns INT, status VARCHAR(16)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS movies (
					id BIGINT PRIMARY KEY, title VARCHAR(255), synopsis TEXT,
					duration_minutes INT, release_date DATE,
					showing_start_date DATE, showing_end_date DATE,
					poster_url VARCHAR(2048), trailer_url VARCHAR(2048)
				)
				""");
		jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS seat_types (id BIGINT PRIMARY KEY, type_code VARCHAR(32))");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS seats (
					id BIGINT PRIMARY KEY, auditorium_id BIGINT, seat_type_id BIGINT,
					seat_row VARCHAR(3), seat_number INT, seat_code VARCHAR(10), status VARCHAR(16)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS showtimes (
					id BIGINT PRIMARY KEY, movie_id BIGINT, auditorium_id BIGINT,
					starts_at TIMESTAMP, ends_at TIMESTAMP,
					regular_price_vnd BIGINT, vip_price_vnd BIGINT, status VARCHAR(16)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS showtime_seats (
					id BIGINT PRIMARY KEY, showtime_id BIGINT, auditorium_id BIGINT, seat_id BIGINT,
					status VARCHAR(16), active_booking_id BIGINT, hold_expires_at TIMESTAMP
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS bookings (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, booking_code VARCHAR(40), user_id BIGINT,
					buyer_name VARCHAR(100), buyer_phone VARCHAR(20), sales_channel VARCHAR(16),
					sold_by_staff_user_id BIGINT, showtime_id BIGINT, status VARCHAR(16),
					total_amount_vnd BIGINT, expires_at TIMESTAMP, created_at TIMESTAMP
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS booking_seats (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, booking_id BIGINT, showtime_id BIGINT,
					showtime_seat_id BIGINT, price_vnd BIGINT
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS payment_transactions (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, booking_id BIGINT, provider VARCHAR(16),
					transaction_type VARCHAR(16), provider_transaction_code VARCHAR(120),
					amount_vnd BIGINT, status VARCHAR(16), qr_code_url VARCHAR(2048),
					checkout_url VARCHAR(2048), qr_image_url VARCHAR(2048),
					created_at TIMESTAMP
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS tickets (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, ticket_code VARCHAR(64) UNIQUE,
					booking_seat_id BIGINT UNIQUE, current_owner_id BIGINT, status VARCHAR(16) DEFAULT 'BOOKED'
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS staff_profiles (
					user_id BIGINT PRIMARY KEY, staff_code VARCHAR(32), cinema_id BIGINT
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS staff_shifts (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, staff_user_id BIGINT, cinema_id BIGINT,
					started_at TIMESTAMP, ended_at TIMESTAMP, status VARCHAR(16)
				)
				""");
	}

	private void clearData() {
		for (String table : List.of("tickets", "payment_transactions", "booking_seats", "bookings",
				"showtime_seats", "staff_shifts", "staff_profiles", "seats", "seat_types",
				"showtimes", "auditoriums", "cinemas", "movies")) {
			jdbcTemplate.update("DELETE FROM " + table);
		}
	}

	private void seedData() {
		LocalDateTime startsAt = LocalDateTime.now(ZoneOffset.UTC).plusHours(2);
		jdbcTemplate.update("""
				INSERT INTO cinemas (id, name, address, phone, status)
				VALUES (?, 'Rạp 1', 'Địa chỉ 1', '0900000000', 'ACTIVE')
				""", CINEMA_ID);
		jdbcTemplate.update("""
				INSERT INTO auditoriums (id, cinema_id, name, seat_rows, seat_columns, status)
				VALUES (?, ?, 'Phòng 1', 5, 5, 'ACTIVE')
				""", AUDITORIUM_ID, CINEMA_ID);
		jdbcTemplate.update("INSERT INTO movies (id, title) VALUES (?, 'Phim thử')", MOVIE_ID);
		jdbcTemplate.update("INSERT INTO seat_types (id, type_code) VALUES (1, 'REGULAR'), (2, 'VIP')");
		jdbcTemplate.update("""
				INSERT INTO seats (id, auditorium_id, seat_type_id, seat_row, seat_number, seat_code, status)
				VALUES (?, ?, 1, 'A', 1, 'A1', 'ACTIVE'), (?, ?, 2, 'A', 2, 'A2', 'ACTIVE')
				""", REGULAR_SEAT_ID, AUDITORIUM_ID, VIP_SEAT_ID, AUDITORIUM_ID);
		jdbcTemplate.update("""
				INSERT INTO showtimes (id, movie_id, auditorium_id, starts_at, ends_at,
					regular_price_vnd, vip_price_vnd, status)
				VALUES (?, ?, ?, ?, ?, 100000, 150000, 'SCHEDULED')
				""", SHOWTIME_ID, MOVIE_ID, AUDITORIUM_ID, Timestamp.valueOf(startsAt),
				Timestamp.valueOf(startsAt.plusHours(2)));
		jdbcTemplate.update("""
				INSERT INTO showtime_seats (id, showtime_id, auditorium_id, seat_id, status)
				VALUES (?, ?, ?, ?, 'AVAILABLE'), (?, ?, ?, ?, 'AVAILABLE')
				""", REGULAR_SHOWTIME_SEAT_ID, SHOWTIME_ID, AUDITORIUM_ID, REGULAR_SEAT_ID,
				VIP_SHOWTIME_SEAT_ID, SHOWTIME_ID, AUDITORIUM_ID, VIP_SEAT_ID);
		jdbcTemplate.update("INSERT INTO staff_profiles (user_id, staff_code, cinema_id) VALUES (?, 'STF-501', ?)",
				STAFF_USER_ID, CINEMA_ID);
		jdbcTemplate.update("""
				INSERT INTO staff_shifts (staff_user_id, cinema_id, started_at, status)
				VALUES (?, ?, ?, 'IN_PROGRESS')
				""", STAFF_USER_ID, CINEMA_ID, Timestamp.valueOf(startsAt.minusHours(1)));
	}
}
