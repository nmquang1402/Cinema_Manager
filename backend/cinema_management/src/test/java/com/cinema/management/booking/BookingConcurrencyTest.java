package com.cinema.management.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import com.cinema.management.common.ApiException;
import com.cinema.management.common.CinemaDtos.BookingRequest;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:cinema_test_booking_concurrency;MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000")
public class BookingConcurrencyTest {

	private static final long CINEMA_ID = 92001;
	private static final long AUDITORIUM_ID = 92002;
	private static final long MOVIE_ID = 92003;
	private static final long SHOWTIME_ID = 92004;
	private static final long REGULAR_SEAT_TYPE_ID = 92005;
	private static final long FIRST_SEAT_ID = 92101;
	private static final long SECOND_SEAT_ID = 92102;
	private static final long FIRST_SHOWTIME_SEAT_ID = 92201;
	private static final long SECOND_SHOWTIME_SEAT_ID = 92202;
	private static final long FIRST_CUSTOMER_ID = 92301;
	private static final long SECOND_CUSTOMER_ID = 92302;

	@Autowired
	private com.cinema.management.booking.customer.CustomerBookingService bookingService;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@BeforeEach
	void createBookingTables() {
		jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS cinemas (id BIGINT PRIMARY KEY, name VARCHAR(100), address VARCHAR(255), status VARCHAR(32))");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS auditoriums (
					id BIGINT PRIMARY KEY, cinema_id BIGINT, name VARCHAR(100), status VARCHAR(32)
				)
				""");
		jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS movies (id BIGINT PRIMARY KEY, title VARCHAR(200))");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS seat_types (id BIGINT PRIMARY KEY, type_code VARCHAR(32))
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS seats (
					id BIGINT PRIMARY KEY, seat_row VARCHAR(3), seat_number INT,
					seat_code VARCHAR(10), seat_type_id BIGINT
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS showtimes (
					id BIGINT PRIMARY KEY, movie_id BIGINT, auditorium_id BIGINT, status VARCHAR(32),
					starts_at TIMESTAMP, ends_at TIMESTAMP,
					regular_price_vnd BIGINT, vip_price_vnd BIGINT
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS showtime_seats (
					id BIGINT PRIMARY KEY, showtime_id BIGINT, seat_id BIGINT, status VARCHAR(32),
					active_booking_id BIGINT, hold_expires_at TIMESTAMP
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS bookings (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, booking_code VARCHAR(40), user_id BIGINT,
					showtime_id BIGINT, status VARCHAR(32), total_amount_vnd BIGINT,
					expires_at TIMESTAMP, created_at TIMESTAMP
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
					id BIGINT AUTO_INCREMENT PRIMARY KEY, booking_id BIGINT, status VARCHAR(32)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS tickets (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, ticket_code VARCHAR(64),
					booking_seat_id BIGINT, status VARCHAR(32)
				)
				""");

		jdbcTemplate.update("DELETE FROM tickets");
		jdbcTemplate.update("DELETE FROM payment_transactions");
		jdbcTemplate.update("DELETE FROM booking_seats");
		jdbcTemplate.update("DELETE FROM bookings");
		jdbcTemplate.update("DELETE FROM showtime_seats WHERE id IN (?, ?)",
				FIRST_SHOWTIME_SEAT_ID, SECOND_SHOWTIME_SEAT_ID);
		jdbcTemplate.update("DELETE FROM showtimes WHERE id = ?", SHOWTIME_ID);
		jdbcTemplate.update("DELETE FROM seats WHERE id IN (?, ?)", FIRST_SEAT_ID, SECOND_SEAT_ID);
		jdbcTemplate.update("DELETE FROM seat_types WHERE id = ?", REGULAR_SEAT_TYPE_ID);
		jdbcTemplate.update("DELETE FROM movies WHERE id = ?", MOVIE_ID);
		jdbcTemplate.update("DELETE FROM auditoriums WHERE id = ?", AUDITORIUM_ID);
		jdbcTemplate.update("DELETE FROM cinemas WHERE id = ?", CINEMA_ID);

		LocalDateTime startsAt = LocalDateTime.now(ZoneOffset.UTC).plusHours(2);
		jdbcTemplate.update("INSERT INTO cinemas (id, name, address, status) VALUES (?, 'Rạp thử', 'Địa chỉ', 'ACTIVE')", CINEMA_ID);
		jdbcTemplate.update("""
				INSERT INTO auditoriums (id, cinema_id, name, status) VALUES (?, ?, 'Phòng 1', 'ACTIVE')
				""", AUDITORIUM_ID, CINEMA_ID);
		jdbcTemplate.update("INSERT INTO movies (id, title) VALUES (?, 'Phim thử')", MOVIE_ID);
		jdbcTemplate.update("INSERT INTO seat_types (id, type_code) VALUES (?, 'REGULAR')", REGULAR_SEAT_TYPE_ID);
		jdbcTemplate.update("""
				INSERT INTO showtimes (id, movie_id, auditorium_id, status, starts_at, ends_at,
					regular_price_vnd, vip_price_vnd)
				VALUES (?, ?, ?, 'SCHEDULED', ?, ?, 100000, 150000)
				""", SHOWTIME_ID, MOVIE_ID, AUDITORIUM_ID,
				Timestamp.valueOf(startsAt), Timestamp.valueOf(startsAt.plusHours(2)));
		jdbcTemplate.update("""
				INSERT INTO seats (id, seat_row, seat_number, seat_code, seat_type_id)
				VALUES (?, 'A', 1, 'A1', ?), (?, 'A', 2, 'A2', ?)
				""", FIRST_SEAT_ID, REGULAR_SEAT_TYPE_ID, SECOND_SEAT_ID, REGULAR_SEAT_TYPE_ID);
		jdbcTemplate.update("""
				INSERT INTO showtime_seats (id, showtime_id, seat_id, status)
				VALUES (?, ?, ?, 'AVAILABLE'), (?, ?, ?, 'AVAILABLE')
				""", FIRST_SHOWTIME_SEAT_ID, SHOWTIME_ID, FIRST_SEAT_ID,
				SECOND_SHOWTIME_SEAT_ID, SHOWTIME_ID, SECOND_SEAT_ID);
	}

	@Test
	void twoCustomersBookingTheSameSeatAtOnceLetOnlyOneSucceed() throws Exception {
		List<Outcome> outcomes = bookSimultaneously(
				List.of(FIRST_CUSTOMER_ID, SECOND_CUSTOMER_ID), FIRST_SEAT_ID);

		long successes = outcomes.stream().filter(Outcome::succeeded).count();
		long conflicts = outcomes.stream().filter((outcome) ->
				outcome.error instanceof ApiException apiException
						&& apiException.getStatus().value() == 409).count();

		assertEquals(1, successes, diagnostic(outcomes));
		assertEquals(1, conflicts, diagnostic(outcomes));
		assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM bookings", Integer.class));
		assertEquals("HELD", jdbcTemplate.queryForObject(
				"SELECT status FROM showtime_seats WHERE id = ?", String.class, FIRST_SHOWTIME_SEAT_ID));
		assertEquals(1, jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM booking_seats WHERE showtime_seat_id = ?
				""", Integer.class, FIRST_SHOWTIME_SEAT_ID));
	}

	@Test
	void twoCustomersBookingDifferentSeatsAtOnceBothSucceed() throws Exception {
		List<Outcome> outcomes = bookSimultaneously(
				List.of(FIRST_CUSTOMER_ID, SECOND_CUSTOMER_ID),
				FIRST_SEAT_ID, SECOND_SEAT_ID);

		assertEquals(2, outcomes.stream().filter(Outcome::succeeded).count(), diagnostic(outcomes));
		assertEquals(2, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM bookings", Integer.class));
	}

	private List<Outcome> bookSimultaneously(List<Long> userIds, long... seatIds) throws Exception {
		ExecutorService pool = Executors.newFixedThreadPool(userIds.size());
		CountDownLatch ready = new CountDownLatch(userIds.size());
		CountDownLatch start = new CountDownLatch(1);
		List<Future<Outcome>> futures = new ArrayList<>();
		try {
			for (int index = 0; index < userIds.size(); index++) {
				long userId = userIds.get(index);
				long seatId = seatIds[Math.min(index, seatIds.length - 1)];
				futures.add(pool.submit(() -> {
					ready.countDown();
					start.await(5, TimeUnit.SECONDS);
					try {
						Map<String, Object> booking = bookingService.createBooking(
								userId, new BookingRequest(SHOWTIME_ID, List.of(seatId)));
						return new Outcome(booking, null);
					} catch (Exception exception) {
						return new Outcome(null, exception);
					}
				}));
			}
			assertTrue(ready.await(5, TimeUnit.SECONDS));
			start.countDown();
			List<Outcome> outcomes = new ArrayList<>();
			for (Future<Outcome> future : futures) {
				outcomes.add(future.get(15, TimeUnit.SECONDS));
			}
			return outcomes;
		} finally {
			pool.shutdownNow();
		}
	}

	private String diagnostic(List<Outcome> outcomes) {
		return outcomes.stream()
				.map((outcome) -> outcome.error == null ? "OK" : outcome.error.toString())
				.toList()
				.toString();
	}

	private record Outcome(Map<String, Object> booking, Exception error) {
		boolean succeeded() {
			return error == null && booking != null;
		}
	}
}
