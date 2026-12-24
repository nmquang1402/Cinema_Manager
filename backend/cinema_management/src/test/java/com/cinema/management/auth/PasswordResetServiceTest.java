package com.cinema.management.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import com.cinema.management.common.ApiException;
import com.cinema.management.user.UserRepository;

class PasswordResetServiceTest {

	private static final Pattern OTP_PATTERN = Pattern.compile("\\b(\\d{6})\\b");

	private JdbcTemplate jdbcTemplate;
	private JavaMailSender mailSender;
	private UserRepository userRepository;
	private BCryptPasswordEncoder passwordEncoder;
	private PasswordResetService service;

	@BeforeEach
	void setUp() {
		DriverManagerDataSource dataSource = new DriverManagerDataSource(
				"jdbc:h2:mem:password_reset_test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1", "sa", "");
		jdbcTemplate = new JdbcTemplate(dataSource);
		jdbcTemplate.execute("DROP ALL OBJECTS");
		jdbcTemplate.execute("""
				CREATE TABLE users (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, email VARCHAR(190), password VARCHAR(255)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE password_reset_otps (
					email VARCHAR(190) PRIMARY KEY, otp_hash VARCHAR(100), expires_at TIMESTAMP,
					attempts TINYINT DEFAULT 0, updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
				)
				""");
		mailSender = mock(JavaMailSender.class);
		userRepository = mock(UserRepository.class);
		passwordEncoder = new BCryptPasswordEncoder();
		service = new PasswordResetService(
				jdbcTemplate, userRepository, passwordEncoder, mailSender, true, false, "no-reply@lotte.local");
	}

	@Test
	void requestSendsSixDigitOtpAndStoresOnlyItsHash() {
		long userId = insertUser("user@example.com", "old-password-123");
		when(userRepository.existsByEmail("user@example.com")).thenReturn(true);

		service.request("  User@Example.com  ");

		String otp = sentOtp();
		assertTrue(otp.matches("\\d{6}"));
		String storedHash = jdbcTemplate.queryForObject(
				"SELECT otp_hash FROM password_reset_otps WHERE email = ?", String.class, "user@example.com");
		assertTrue(passwordEncoder.matches(otp, storedHash));
		assertFalse(storedHash.contains(otp));
		LocalDateTime expiresAt = jdbcTemplate.queryForObject(
				"SELECT expires_at FROM password_reset_otps WHERE email = ?", LocalDateTime.class, "user@example.com");
		long minutes = Duration.between(LocalDateTime.now(ZoneOffset.UTC), expiresAt).toMinutes();
		assertTrue(minutes >= 2 && minutes <= 3, "OTP phải hết hạn sau khoảng 3 phút, thực tế: " + minutes);
		assertEquals(0, jdbcTemplate.queryForObject(
				"SELECT attempts FROM password_reset_otps WHERE email = ?", Integer.class, "user@example.com"));
		String password = jdbcTemplate.queryForObject(
				"SELECT password FROM users WHERE id = ?", String.class, userId);
		assertTrue(passwordEncoder.matches("old-password-123", password));
	}

	@Test
	void requestForUnknownEmailReturnsQuietlyAndSendsNothing() {
		when(userRepository.existsByEmail("missing@example.com")).thenReturn(false);

		service.request("missing@example.com");

		verify(mailSender, never()).send(any(SimpleMailMessage.class));
		assertEquals(0, countOtps());
	}

	@Test
	void confirmWithCorrectOtpChangesPasswordAndInvalidatesOtp() {
		long userId = insertUser("reset@example.com", "old-password-123");
		when(userRepository.existsByEmail("reset@example.com")).thenReturn(true);
		service.request("reset@example.com");
		String otp = sentOtp();

		service.confirm("reset@example.com", otp, "new-password-456");

		String password = jdbcTemplate.queryForObject(
				"SELECT password FROM users WHERE id = ?", String.class, userId);
		assertTrue(passwordEncoder.matches("new-password-456", password));
		assertFalse(passwordEncoder.matches("old-password-123", password));
		assertEquals(0, countOtps());
	}

	@Test
	void confirmWithWrongOtpCountsAttemptAndKeepsOldPassword() {
		long userId = insertUser("wrong@example.com", "old-password-123");
		when(userRepository.existsByEmail("wrong@example.com")).thenReturn(true);
		service.request("wrong@example.com");
		String otp = sentOtp();
		String wrongOtp = otp.equals("000000") ? "111111" : "000000";

		ApiException error = assertThrows(ApiException.class,
				() -> service.confirm("wrong@example.com", wrongOtp, "new-password-456"));

		assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
		assertEquals("Mã OTP không hợp lệ hoặc đã hết hạn", error.getMessage());
		assertEquals(1, jdbcTemplate.queryForObject(
				"SELECT attempts FROM password_reset_otps WHERE email = ?", Integer.class, "wrong@example.com"));
		String password = jdbcTemplate.queryForObject(
				"SELECT password FROM users WHERE id = ?", String.class, userId);
		assertTrue(passwordEncoder.matches("old-password-123", password));
	}

	@Test
	void confirmRejectsAndDeletesExpiredOtp() {
		long userId = insertUser("expired@example.com", "old-password-123");
		when(userRepository.existsByEmail("expired@example.com")).thenReturn(true);
		service.request("expired@example.com");
		String otp = sentOtp();
		jdbcTemplate.update("UPDATE password_reset_otps SET expires_at = ? WHERE email = ?",
				Timestamp.valueOf(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1)), "expired@example.com");

		ApiException error = assertThrows(ApiException.class,
				() -> service.confirm("expired@example.com", otp, "new-password-456"));

		assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
		assertEquals(0, countOtps());
		String password = jdbcTemplate.queryForObject(
				"SELECT password FROM users WHERE id = ?", String.class, userId);
		assertTrue(passwordEncoder.matches("old-password-123", password));
	}

	@Test
	void confirmLocksOutAfterTooManyWrongAttempts() {
		long userId = insertUser("locked@example.com", "old-password-123");
		when(userRepository.existsByEmail("locked@example.com")).thenReturn(true);
		service.request("locked@example.com");
		String otp = sentOtp();
		jdbcTemplate.update("UPDATE password_reset_otps SET attempts = 5 WHERE email = ?", "locked@example.com");

		ApiException error = assertThrows(ApiException.class,
				() -> service.confirm("locked@example.com", otp, "new-password-456"));

		assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
		assertEquals(0, countOtps());
		String password = jdbcTemplate.queryForObject(
				"SELECT password FROM users WHERE id = ?", String.class, userId);
		assertTrue(passwordEncoder.matches("old-password-123", password));
	}

	@Test
	void repeatedRequestWithinOneMinuteDoesNotSendAnotherOtp() {
		insertUser("throttle@example.com", "old-password-123");
		when(userRepository.existsByEmail("throttle@example.com")).thenReturn(true);
		service.request("throttle@example.com");
		String firstHash = jdbcTemplate.queryForObject(
				"SELECT otp_hash FROM password_reset_otps WHERE email = ?", String.class, "throttle@example.com");
		verify(mailSender, times(1)).send(any(SimpleMailMessage.class));

		service.request("throttle@example.com");

		verify(mailSender, times(1)).send(any(SimpleMailMessage.class));
		assertEquals(firstHash, jdbcTemplate.queryForObject(
				"SELECT otp_hash FROM password_reset_otps WHERE email = ?", String.class, "throttle@example.com"));
	}

	@Test
	void requestIsUnavailableWhenNoDeliveryMethodIsConfigured() {
		PasswordResetService unconfigured = new PasswordResetService(
				jdbcTemplate, userRepository, passwordEncoder, mailSender, false, false, "no-reply@lotte.local");

		ApiException error = assertThrows(ApiException.class, () -> unconfigured.request("user@example.com"));

		assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatus());
		assertEquals("Chưa cấu hình phương thức gửi mã OTP", error.getMessage());
	}

	private long insertUser(String email, String rawPassword) {
		jdbcTemplate.update("INSERT INTO users (email, password) VALUES (?, ?)",
				email, passwordEncoder.encode(rawPassword));
		return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
	}

	private int countOtps() {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM password_reset_otps", Integer.class);
	}

	private String sentOtp() {
		ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
		verify(mailSender).send(captor.capture());
		String text = captor.getValue().getText();
		Matcher matcher = OTP_PATTERN.matcher(text == null ? "" : text);
		assertTrue(matcher.find(), "Email OTP phải chứa mã 6 chữ số: " + text);
		return matcher.group(1);
	}
}
