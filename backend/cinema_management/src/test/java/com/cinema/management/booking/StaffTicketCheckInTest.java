package com.cinema.management.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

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

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:cinema_test_staff_tickets;MODE=MySQL;DB_CLOSE_DELAY=-1")
public class StaffTicketCheckInTest {

	private static final long STAFF_USER_ID = 91001;
	private static final long OTHER_STAFF_USER_ID = 91002;
	private static final long CINEMA_ID = 91003;
	private static final long CUSTOMER_USER_ID = 91004;
	private static final long TICKET_ID = 91005;
	private static final long SHIFT_ID = 91006;
	private static final long COMPLETED_SHIFT_ID = 91007;

	@Autowired
	private com.cinema.management.booking.ticket.TicketService bookingService;

	@Autowired
	private com.cinema.management.booking.shift.ShiftService shiftService;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@BeforeEach
	void createTicketLookupTables() {
		jdbcTemplate.execute("""
				CREATE ALIAS IF NOT EXISTS UTC_TIMESTAMP
				FOR "com.cinema.management.booking.StaffTicketCheckInTest.utcTimestamp"
				""");
		jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS cinemas (id BIGINT PRIMARY KEY, name VARCHAR(100))");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS auditoriums (
					id BIGINT PRIMARY KEY, cinema_id BIGINT, name VARCHAR(100)
				)
				""");
		jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS movies (id BIGINT PRIMARY KEY, title VARCHAR(200))");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS showtimes (
					id BIGINT PRIMARY KEY, movie_id BIGINT, auditorium_id BIGINT,
					starts_at TIMESTAMP, ends_at TIMESTAMP
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS seats (
					id BIGINT PRIMARY KEY, seat_row VARCHAR(3), seat_number INT, seat_code VARCHAR(10)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS showtime_seats (
					id BIGINT PRIMARY KEY, showtime_id BIGINT, seat_id BIGINT
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS bookings (
					id BIGINT PRIMARY KEY, booking_code VARCHAR(64),
					buyer_name VARCHAR(100), buyer_phone VARCHAR(20)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS booking_seats (
					id BIGINT PRIMARY KEY, booking_id BIGINT, showtime_seat_id BIGINT
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS tickets (
					id BIGINT PRIMARY KEY, ticket_code VARCHAR(64), status VARCHAR(32),
					booking_seat_id BIGINT, current_owner_id BIGINT
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS staff_shifts (
					id BIGINT PRIMARY KEY, staff_user_id BIGINT, cinema_id BIGINT,
					started_at TIMESTAMP, ended_at TIMESTAMP, status VARCHAR(32)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS staff_profiles (
					user_id BIGINT PRIMARY KEY, staff_code VARCHAR(32), cinema_id BIGINT
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS ticket_checkins (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, ticket_id BIGINT,
					staff_user_id BIGINT, checked_in_at TIMESTAMP
				)
				""");

		jdbcTemplate.update("DELETE FROM ticket_checkins WHERE ticket_id = ?", TICKET_ID);
		jdbcTemplate.update("DELETE FROM tickets WHERE id = ?", TICKET_ID);
		jdbcTemplate.update("DELETE FROM booking_seats WHERE id = 91011");
		jdbcTemplate.update("DELETE FROM showtime_seats WHERE id = 91012");
		jdbcTemplate.update("DELETE FROM bookings WHERE id = 91013");
		jdbcTemplate.update("DELETE FROM showtimes WHERE id = 91014");
		jdbcTemplate.update("DELETE FROM seats WHERE id = 91015");
		jdbcTemplate.update("DELETE FROM movies WHERE id = 91016");
		jdbcTemplate.update("DELETE FROM auditoriums WHERE id = 91017");
		jdbcTemplate.update("DELETE FROM cinemas WHERE id = ?", CINEMA_ID);
		jdbcTemplate.update("DELETE FROM users WHERE id = ?", CUSTOMER_USER_ID);
		jdbcTemplate.update("DELETE FROM staff_shifts WHERE id IN (?, ?)", SHIFT_ID, COMPLETED_SHIFT_ID);
		jdbcTemplate.update("DELETE FROM staff_profiles WHERE user_id IN (?, ?)", STAFF_USER_ID, OTHER_STAFF_USER_ID);

		LocalDateTime startsAt = LocalDateTime.now(ZoneOffset.UTC).plusMinutes(10);
		jdbcTemplate.update("INSERT INTO cinemas (id, name) VALUES (?, 'Rạp thử')", CINEMA_ID);
		jdbcTemplate.update("INSERT INTO auditoriums (id, cinema_id, name) VALUES (91017, ?, 'Phòng 1')", CINEMA_ID);
		jdbcTemplate.update("INSERT INTO movies (id, title) VALUES (91016, 'Phim thử')");
		jdbcTemplate.update("""
				INSERT INTO showtimes (id, movie_id, auditorium_id, starts_at, ends_at)
				VALUES (91014, 91016, 91017, ?, ?)
				""", Timestamp.valueOf(startsAt), Timestamp.valueOf(startsAt.plusHours(2)));
		jdbcTemplate.update("INSERT INTO seats (id, seat_row, seat_number, seat_code) VALUES (91015, 'C', 3, 'C3')");
		jdbcTemplate.update("INSERT INTO showtime_seats (id, showtime_id, seat_id) VALUES (91012, 91014, 91015)");
		jdbcTemplate.update("""
				INSERT INTO bookings (id, booking_code, buyer_name, buyer_phone)
				VALUES (91013, 'LM-16', 'Nguyễn An', '0901000001')
				""");
		jdbcTemplate.update("INSERT INTO booking_seats (id, booking_id, showtime_seat_id) VALUES (91011, 91013, 91012)");
		jdbcTemplate.update("""
				INSERT INTO tickets (id, ticket_code, status, booking_seat_id, current_owner_id)
				VALUES (?, 'TK-2026-0001', 'BOOKED', 91011, ?)
				""", TICKET_ID, CUSTOMER_USER_ID);
		jdbcTemplate.update("""
				INSERT INTO users (id, email, full_name, phone, password, status, created_at)
				VALUES (?, 'an.nguyen@example.com', 'Nguyễn An', '0901000001', 'password', 'ACTIVE', CURRENT_TIMESTAMP)
				""", CUSTOMER_USER_ID);
		jdbcTemplate.update("""
				INSERT INTO staff_profiles (user_id, staff_code, cinema_id) VALUES (?, 'STF-0001', ?)
				""", STAFF_USER_ID, CINEMA_ID);
		jdbcTemplate.update("""
				INSERT INTO staff_shifts (id, staff_user_id, cinema_id, started_at, status)
				VALUES (?, ?, ?, ?, 'IN_PROGRESS'), (?, ?, ?, ?, 'COMPLETED')
				""",
				SHIFT_ID, STAFF_USER_ID, CINEMA_ID, Timestamp.valueOf(startsAt.minusHours(1)),
				COMPLETED_SHIFT_ID, OTHER_STAFF_USER_ID, CINEMA_ID, Timestamp.valueOf(startsAt.minusHours(3)));
	}

	@Test
	void findsTicketWhenStaffEntersSpacedPhoneNumber() {
		List<Map<String, Object>> results = bookingService.searchTickets(STAFF_USER_ID, "0901 000 001");

		assertEquals(1, results.size());
		assertEquals("TK-2026-0001", results.getFirst().get("ticket_code"));
	}

	@Test
	void findsTicketWhenStaffEntersCountryCodePhoneNumber() {
		List<Map<String, Object>> results = bookingService.searchTickets(STAFF_USER_ID, "+84 901 000 001");

		assertEquals(1, results.size());
		assertEquals("TK-2026-0001", results.getFirst().get("ticket_code"));
	}

	@Test
	void checksInTicketLookedUpByPhoneNumber() {
		List<Map<String, Object>> results = bookingService.searchTickets(STAFF_USER_ID, "0901 000 001");

		Map<String, Object> checkedIn = bookingService.checkIn(
				STAFF_USER_ID, (String) results.getFirst().get("ticket_code"));

		assertEquals("CHECKED_IN", checkedIn.get("status"));
		assertEquals("CHECKED_IN", jdbcTemplate.queryForObject(
				"SELECT status FROM tickets WHERE id = ?", String.class, TICKET_ID));
	}

	@Test
	void ignoresOtherStaffCompletedShiftWhenLookingUpTickets() {
		org.junit.jupiter.api.Assertions.assertThrows(
				com.cinema.management.common.ApiException.class,
				() -> bookingService.searchTickets(OTHER_STAFF_USER_ID, "0901000001"));
	}

	@Test
	void returnsOpenShiftForStaffWithActiveShift() {
		Map<String, Object> shift = shiftService.currentShift(STAFF_USER_ID);

		assertEquals(SHIFT_ID, ((Number) shift.get("id")).longValue());
		assertEquals("IN_PROGRESS", shift.get("status"));
	}

	@Test
	void returnsNullWhenStaffHasNoActiveShift() {
		assertNull(shiftService.currentShift(OTHER_STAFF_USER_ID));
	}

	public static Timestamp utcTimestamp() {
		return Timestamp.valueOf(LocalDateTime.now(ZoneOffset.UTC));
	}
}
