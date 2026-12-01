package com.cinema.management;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.cinema.management.cinema.CinemaManagementService;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CinemaManagementApplicationTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private CinemaManagementService cinemaManagementService;

	@Test
	void contextLoads() {
	}

	@Test
	void cancellingShowtimeUpdatesStatusAndReleasesPendingReservations() {
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS showtimes (
					id BIGINT PRIMARY KEY, starts_at TIMESTAMP NOT NULL, status VARCHAR(32) NOT NULL
				)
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

		long showtimeId = 901;
		long bookingId = 902;
		jdbcTemplate.update("""
				INSERT INTO showtimes (id, starts_at, status) VALUES (?, ?, 'SCHEDULED')
				""", showtimeId, java.sql.Timestamp.valueOf(java.time.LocalDateTime.now().plusDays(1)));
		jdbcTemplate.update("""
				INSERT INTO bookings (id, showtime_id, status, expires_at) VALUES (?, ?, 'PENDING', ?)
				""", bookingId, showtimeId, java.sql.Timestamp.valueOf(java.time.LocalDateTime.now().plusMinutes(10)));
		jdbcTemplate.update("""
				INSERT INTO payment_transactions (id, booking_id, status) VALUES (?, ?, 'PENDING')
				""", 903, bookingId);
		jdbcTemplate.update("""
				INSERT INTO showtime_seats (id, showtime_id, status, active_booking_id, hold_expires_at)
				VALUES (?, ?, 'HELD', ?, ?)
				""", 904, showtimeId, bookingId,
				java.sql.Timestamp.valueOf(java.time.LocalDateTime.now().plusMinutes(10)));

		cinemaManagementService.cancelShowtime(showtimeId);

		assertEquals("CANCELLED", jdbcTemplate.queryForObject(
				"SELECT status FROM showtimes WHERE id = ?", String.class, showtimeId));
		assertEquals("CANCELLED", jdbcTemplate.queryForObject(
				"SELECT status FROM bookings WHERE id = ?", String.class, bookingId));
		assertEquals("CANCELLED", jdbcTemplate.queryForObject(
				"SELECT status FROM payment_transactions WHERE id = ?", String.class, 903));
		assertEquals("AVAILABLE", jdbcTemplate.queryForObject(
				"SELECT status FROM showtime_seats WHERE id = ?", String.class, 904));
	}

	@Test
	void registerRejectsDuplicateEmailAndLoginCreatesSession() throws Exception {
		String registration = """
				{"fullName":"Cinema Guest","email":"Guest@Example.com","phone":"0900000001","password":"safe-password-123"}
				""";
		mockMvc.perform(post("/api/auth/register").with(csrf())
				.contentType("application/json").content(registration))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.email").value("guest@example.com"))
				.andExpect(jsonPath("$.roles[0]").value("CUSTOMER"));

		mockMvc.perform(post("/api/auth/register").with(csrf())
				.contentType("application/json").content(registration))
				.andExpect(status().isConflict());

		String login = """
				{"email":"0900000001","password":"safe-password-123"}
				""";
		MockHttpSession session = (MockHttpSession) mockMvc.perform(post("/api/auth/login").with(csrf())
				.contentType("application/json").content(login))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.fullName").value("Cinema Guest"))
				.andReturn().getRequest().getSession(false);

		mockMvc.perform(get("/api/auth/me").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.email").value("guest@example.com"))
				.andExpect(jsonPath("$.roles[0]").value("CUSTOMER"));

		mockMvc.perform(get("/api/admin/test").session(session))
				.andExpect(status().isForbidden());

		mockMvc.perform(get("/api/customer/test").session(session))
				.andExpect(status().isNotFound());
	}

	@Test
	void protectedProfileRequiresLogin() throws Exception {
		mockMvc.perform(get("/api/auth/me"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void publicCatalogCanBeBrowsedWithoutLogin() throws Exception {
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS movies (
					id BIGINT PRIMARY KEY, title VARCHAR(255), synopsis VARCHAR(1000),
					duration_minutes INT, release_date DATE, poster_url VARCHAR(1000),
					trailer_url VARCHAR(1000), status VARCHAR(32)
				)
				""");
		jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS genres (id BIGINT PRIMARY KEY, name VARCHAR(150))");
		jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS movie_genres (movie_id BIGINT, genre_id BIGINT)");
		jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS movie_people (id BIGINT PRIMARY KEY, full_name VARCHAR(150))");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS movie_credits (
					movie_id BIGINT, person_id BIGINT, credit_type VARCHAR(32)
				)
				""");
		jdbcTemplate.update("""
				INSERT INTO movies
					(id, title, synopsis, duration_minutes, release_date, status)
				VALUES (1, 'Public film', 'Demo', 90, DATE '2026-01-01', 'NOW_SHOWING')
				""");

		mockMvc.perform(get("/api/customer/movies"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].TITLE").value("Public film"));
	}

	@Test
	void lockingAnAccountInvalidatesItsExistingSession() throws Exception {
		mockMvc.perform(post("/api/auth/register").with(csrf())
				.contentType("application/json")
				.content("""
						{"fullName":"Locked Guest","email":"locked@example.com","password":"safe-password-123"}
						"""))
				.andExpect(status().isCreated());

		MockHttpSession session = (MockHttpSession) mockMvc.perform(post("/api/auth/login").with(csrf())
				.contentType("application/json")
				.content("""
						{"email":"locked@example.com","password":"safe-password-123"}
						"""))
				.andExpect(status().isOk())
				.andReturn().getRequest().getSession(false);

		jdbcTemplate.update("UPDATE users SET status = 'LOCKED' WHERE email = ?", "locked@example.com");
		mockMvc.perform(get("/api/customer/movies").session(session))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void passwordResetRequestDoesNotRevealWhetherEmailExists() throws Exception {
		mockMvc.perform(post("/api/auth/password-reset/request").with(csrf())
				.contentType("application/json")
				.content("""
						{"email":"missing@example.com"}
						"""))
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.message").exists());
	}
}
