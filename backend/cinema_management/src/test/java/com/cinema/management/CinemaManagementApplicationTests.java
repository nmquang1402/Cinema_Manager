package com.cinema.management;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.LoggerFactory;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.cinema.management.admin.AdminManagementService;
import com.cinema.management.auth.RegistrationService;
import com.cinema.management.auth.SessionExpiryFilter;
import com.cinema.management.cinema.CinemaManagementService;
import com.cinema.management.catalog.MovieCatalogService;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:cinema_test_main;MODE=MySQL;DB_CLOSE_DELAY=-1")
class CinemaManagementApplicationTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private CinemaManagementService cinemaManagementService;

	@Autowired
	private AdminManagementService adminManagementService;

	@Autowired
	private MovieCatalogService movieCatalogService;

	@BeforeEach
	void ensurePendingRegistrationsTable() {
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS pending_registrations (
					email VARCHAR(190) PRIMARY KEY,
					full_name VARCHAR(100) NOT NULL,
					phone VARCHAR(20),
					password_hash VARCHAR(255) NOT NULL,
					otp_hash VARCHAR(100) NOT NULL,
					expires_at TIMESTAMP NOT NULL,
					attempts TINYINT NOT NULL DEFAULT 0,
					updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
				)
				""");
	}

	@FunctionalInterface
	private interface CheckedRunnable {
		void run() throws Exception;
	}

	private String captureRegistrationOtp(CheckedRunnable action) throws Exception {
		Logger logger = (Logger) LoggerFactory.getLogger(RegistrationService.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		try {
			action.run();
		} finally {
			logger.detachAppender(appender);
		}
		String otp = null;
		for (ILoggingEvent event : appender.list) {
			Matcher matcher = Pattern.compile("Development registration OTP: (\\d{6})")
					.matcher(event.getFormattedMessage());
			if (matcher.find()) {
				otp = matcher.group(1);
			}
		}
		if (otp == null) {
			throw new AssertionError("Không tìm thấy OTP đăng ký trong log");
		}
		return otp;
	}

	private long registerVerifiedUser(String fullName, String email, String password) throws Exception {
		String registration = """
				{"fullName":"%s","email":"%s","password":"%s"}
				""".formatted(fullName, email, password);
		String otp = captureRegistrationOtp(() -> mockMvc.perform(post("/api/auth/register").with(csrf())
				.contentType("application/json").content(registration))
				.andExpect(status().isAccepted()));
		mockMvc.perform(post("/api/auth/register/verify").with(csrf())
				.contentType("application/json")
				.content("""
						{"email":"%s","otp":"%s"}
						""".formatted(email, otp)))
				.andExpect(status().isOk());
		return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
	}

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
	void registerRequiresEmailOtpBeforeLoginAndRejectsDuplicates() throws Exception {
		String registration = """
				{"fullName":"Cinema Guest","email":"Guest@Example.com","phone":"0900000001","password":"safe-password-123"}
				""";
		String otp = captureRegistrationOtp(() -> mockMvc.perform(post("/api/auth/register").with(csrf())
				.contentType("application/json").content(registration))
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.email").value("guest@example.com"))
				.andExpect(jsonPath("$.message").exists()));

		mockMvc.perform(post("/api/auth/register").with(csrf())
				.contentType("application/json").content(registration))
				.andExpect(status().isConflict());

		mockMvc.perform(post("/api/auth/register").with(csrf())
				.contentType("application/json").content("""
						{"fullName":"Guest Phone Duplicate","email":"guest2@example.com",
							"phone":"0900000001","password":"safe-password-123"}
						"""))
				.andExpect(status().isConflict());

		String login = """
				{"email":"0900000001","password":"safe-password-123"}
				""";
		mockMvc.perform(post("/api/auth/login").with(csrf())
				.contentType("application/json").content(login))
				.andExpect(status().isUnauthorized());

		String wrongOtp = otp.equals("000000") ? "111111" : "000000";
		mockMvc.perform(post("/api/auth/register/verify").with(csrf())
				.contentType("application/json")
				.content("""
						{"email":"guest@example.com","otp":"%s"}
						""".formatted(wrongOtp)))
				.andExpect(status().isBadRequest());

		mockMvc.perform(post("/api/auth/register/verify").with(csrf())
				.contentType("application/json")
				.content("""
						{"email":"guest@example.com","otp":"%s"}
						""".formatted(otp)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.message").exists());

		MockHttpSession session = (MockHttpSession) mockMvc.perform(post("/api/auth/login").with(csrf())
				.contentType("application/json").content(login))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.fullName").value("Cinema Guest"))
				.andReturn().getRequest().getSession(false);

		Instant expiry = (Instant) session.getAttribute(SessionExpiryFilter.SESSION_EXPIRY_ATTRIBUTE);
		assertNotNull(expiry);
		assertTrue(expiry.isAfter(Instant.now()));
		assertTrue(expiry.isBefore(Instant.now().plus(java.time.Duration.ofMinutes(61))));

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
					showing_start_date DATE, showing_end_date DATE,
					trailer_url VARCHAR(1000)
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
		jdbcTemplate.update("DELETE FROM movies");
		jdbcTemplate.update("""
				INSERT INTO movies
					(id, title, synopsis, duration_minutes, release_date, showing_start_date, showing_end_date)
				VALUES (?, 'Public film', 'Demo', 90, ?, ?, ?)
				""", 1, LocalDate.of(2026, 1, 1), LocalDate.now().minusDays(1), LocalDate.now().plusDays(1));

		mockMvc.perform(get("/api/customer/movies"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].TITLE").value("Public film"));
		jdbcTemplate.update("DELETE FROM movies");
	}

	@Test
	void movieStatusIsCalculatedFromShowingPeriod() throws Exception {
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS movies (
					id BIGINT PRIMARY KEY, title VARCHAR(255), synopsis VARCHAR(1000),
					duration_minutes INT, release_date DATE, poster_url VARCHAR(1000),
					showing_start_date DATE, showing_end_date DATE,
					trailer_url VARCHAR(1000)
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
		long movieId = 7891;
		LocalDate today = LocalDate.now();
		jdbcTemplate.update("""
				INSERT INTO movies
					(id, title, duration_minutes, showing_start_date, showing_end_date)
				VALUES (?, 'Scheduled film', 90, NULL, NULL)
				""", movieId);

		assertEquals("UNSCHEDULED", movieCatalogService.getMovie(movieId).get("STATUS"));
		jdbcTemplate.update("""
				UPDATE movies SET showing_start_date = ?, showing_end_date = ? WHERE id = ?
				""", today.plusDays(2), today.plusDays(4), movieId);
		assertEquals("COMING_SOON", movieCatalogService.getMovie(movieId).get("STATUS"));

		jdbcTemplate.update("""
				UPDATE movies SET showing_start_date = ?, showing_end_date = ? WHERE id = ?
				""", today, today, movieId);
		assertEquals("NOW_SHOWING", movieCatalogService.getMovie(movieId).get("STATUS"));

		jdbcTemplate.update("UPDATE movies SET showing_end_date = ? WHERE id = ?", today.minusDays(1), movieId);
		assertEquals("ENDED", movieCatalogService.getMovie(movieId).get("STATUS"));
	}

	@Test
	void lockingAnAccountInvalidatesItsExistingSession() throws Exception {
		registerVerifiedUser("Locked Guest", "locked@example.com", "safe-password-123");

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
	void roleFilteredAccountsRetainEveryAssignedRole() throws Exception {
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS cinemas (
					id BIGINT PRIMARY KEY, name VARCHAR(150)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS staff_profiles (
					user_id BIGINT PRIMARY KEY, staff_code VARCHAR(32), cinema_id BIGINT
				)
				""");
		long userId = registerVerifiedUser("Multi-role Guest", "multi-role@example.com", "safe-password-123");
		long staffRoleId = jdbcTemplate.queryForObject(
				"SELECT id FROM roles WHERE role_code = 'STAFF'", Long.class);
		jdbcTemplate.update(
				"INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)", userId, staffRoleId);

		for (String role : List.of("CUSTOMER", "STAFF")) {
			Map<String, Object> account = adminManagementService.users(null, role, null).stream()
					.filter(result -> "multi-role@example.com".equals(
							result.entrySet().stream()
									.filter(entry -> entry.getKey().equalsIgnoreCase("email"))
									.map(Map.Entry::getValue)
									.findFirst()
									.orElse(null)))
					.findFirst()
					.orElseThrow();
			Object assignedRoles = account.entrySet().stream()
					.filter(entry -> entry.getKey().equalsIgnoreCase("roles"))
					.map(Map.Entry::getValue)
					.findFirst()
					.orElseThrow();
			assertEquals("CUSTOMER,STAFF", assignedRoles);
		}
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
