package com.cinema.management.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:cinema_test_expiry;MODE=MySQL;DB_CLOSE_DELAY=-1")
public class BookingServiceExpiryTest {

	private static final long EXPIRED_BOOKING_ID = 82001;
	private static final long ACTIVE_BOOKING_ID = 82002;
	private static final long EXPIRED_PAYMENT_ID = 82011;
	private static final long ACTIVE_PAYMENT_ID = 82012;

	@Autowired
	private com.cinema.management.booking.expiry.BookingExpiryService bookingExpiryService;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@BeforeEach
	void createBookingExpiryTables() {
		jdbcTemplate.execute("""
				CREATE ALIAS IF NOT EXISTS UTC_TIMESTAMP
				FOR "com.cinema.management.booking.BookingServiceExpiryTest.utcTimestamp"
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS bookings (
					id BIGINT PRIMARY KEY, showtime_id BIGINT, status VARCHAR(32), expires_at TIMESTAMP
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS payment_transactions (
					id BIGINT PRIMARY KEY, booking_id BIGINT, status VARCHAR(32)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS showtime_seats (
					id BIGINT PRIMARY KEY, showtime_id BIGINT, status VARCHAR(32),
					active_booking_id BIGINT, hold_expires_at TIMESTAMP
				)
				""");

		jdbcTemplate.update("DELETE FROM payment_transactions WHERE id IN (?, ?)",
				EXPIRED_PAYMENT_ID, ACTIVE_PAYMENT_ID);
		jdbcTemplate.update("DELETE FROM showtime_seats WHERE id BETWEEN 82021 AND 82023");
		jdbcTemplate.update("DELETE FROM bookings WHERE id IN (?, ?)", EXPIRED_BOOKING_ID, ACTIVE_BOOKING_ID);

		LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
		jdbcTemplate.update("""
				INSERT INTO bookings (id, status, expires_at) VALUES (?, 'PENDING', ?), (?, 'PENDING', ?)
				""", EXPIRED_BOOKING_ID, Timestamp.valueOf(now.minusMinutes(1)),
				ACTIVE_BOOKING_ID, Timestamp.valueOf(now.plusMinutes(10)));
		jdbcTemplate.update("""
				INSERT INTO payment_transactions (id, booking_id, status)
				VALUES (?, ?, 'PENDING'), (?, ?, 'PENDING')
				""", EXPIRED_PAYMENT_ID, EXPIRED_BOOKING_ID, ACTIVE_PAYMENT_ID, ACTIVE_BOOKING_ID);
		jdbcTemplate.update("""
				INSERT INTO showtime_seats (id, status, active_booking_id, hold_expires_at)
				VALUES
					(82021, 'HELD', ?, ?),
					(82022, 'HELD', ?, ?),
					(82023, 'HELD', ?, ?)
				""",
				EXPIRED_BOOKING_ID, Timestamp.valueOf(now.plusMinutes(5)),
				EXPIRED_BOOKING_ID, Timestamp.valueOf(now.minusMinutes(5)),
				ACTIVE_BOOKING_ID, Timestamp.valueOf(now.minusMinutes(5)));
	}

	@Test
	void expiresAllSeatsForExpiredBookingWithoutReleasingAnotherBooking() {
		bookingExpiryService.expireHolds();

		assertEquals("EXPIRED", bookingStatus(EXPIRED_BOOKING_ID));
		assertEquals("CANCELLED", paymentStatus(EXPIRED_PAYMENT_ID));
		assertEquals("AVAILABLE", seatStatus(82021));
		assertEquals("AVAILABLE", seatStatus(82022));
		assertEquals("PENDING", bookingStatus(ACTIVE_BOOKING_ID));
		assertEquals("PENDING", paymentStatus(ACTIVE_PAYMENT_ID));
		assertEquals("HELD", seatStatus(82023));
	}

	private String bookingStatus(long bookingId) {
		return jdbcTemplate.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, bookingId);
	}

	private String paymentStatus(long paymentId) {
		return jdbcTemplate.queryForObject(
				"SELECT status FROM payment_transactions WHERE id = ?", String.class, paymentId);
	}

	private String seatStatus(long seatId) {
		return jdbcTemplate.queryForObject(
				"SELECT status FROM showtime_seats WHERE id = ?", String.class, seatId);
	}

	public static Timestamp utcTimestamp() {
		return Timestamp.valueOf(LocalDateTime.now(ZoneOffset.UTC));
	}
}
