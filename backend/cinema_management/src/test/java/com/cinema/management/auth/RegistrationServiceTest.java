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
import java.util.Optional;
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

import com.cinema.management.auth.AuthDtos.RegisterRequest;
import com.cinema.management.common.ApiException;
import com.cinema.management.user.AppRole;
import com.cinema.management.user.AppUser;
import com.cinema.management.user.RoleRepository;
import com.cinema.management.user.UserRepository;

class RegistrationServiceTest {

	private static final Pattern OTP_PATTERN = Pattern.compile("\\b(\\d{6})\\b");

	private JdbcTemplate jdbcTemplate;
	private JavaMailSender mailSender;
	private UserRepository userRepository;
	private RoleRepository roleRepository;
	private BCryptPasswordEncoder passwordEncoder;
	private RegistrationService service;

	@BeforeEach
	void setUp() {
		DriverManagerDataSource dataSource = new DriverManagerDataSource(
				"jdbc:h2:mem:registration_test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1", "sa", "");
		jdbcTemplate = new JdbcTemplate(dataSource);
		jdbcTemplate.execute("DROP ALL OBJECTS");
		jdbcTemplate.execute("""
				CREATE TABLE pending_registrations (
					email VARCHAR(190) PRIMARY KEY, full_name VARCHAR(100) NOT NULL, phone VARCHAR(20),
					password_hash VARCHAR(255) NOT NULL, otp_hash VARCHAR(100) NOT NULL,
					expires_at TIMESTAMP NOT NULL, attempts TINYINT NOT NULL DEFAULT 0,
					updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
				)
				""");
		mailSender = mock(JavaMailSender.class);
		userRepository = mock(UserRepository.class);
		roleRepository = mock(RoleRepository.class);
		passwordEncoder = new BCryptPasswordEncoder();
		when(roleRepository.findByRoleCode("CUSTOMER"))
				.thenReturn(Optional.of(new AppRole("CUSTOMER", "Khách hàng")));
		when(userRepository.save(any(AppUser.class))).thenAnswer(invocation -> invocation.getArgument(0));
		service = new RegistrationService(
				jdbcTemplate, userRepository, roleRepository, passwordEncoder, mailSender, true, false,
				"no-reply@lotte.local");
	}

	@Test
	void registerStoresPendingRegistrationAndSendsOtp() {
		var response = service.register(new RegisterRequest(
				"  Nguyễn Văn A  ", "  New.User@Example.com ", " 0900000111 ", "safe-password-123"));

		assertEquals("new.user@example.com", response.email());
		assertTrue(response.message().contains("new.user@example.com"));
		String otp = sentOtp();
		assertTrue(otp.matches("\\d{6}"));
		String storedHash = jdbcTemplate.queryForObject(
				"SELECT otp_hash FROM pending_registrations WHERE email = ?", String.class, "new.user@example.com");
		assertTrue(passwordEncoder.matches(otp, storedHash));
		String passwordHash = jdbcTemplate.queryForObject(
				"SELECT password_hash FROM pending_registrations WHERE email = ?", String.class, "new.user@example.com");
		assertTrue(passwordEncoder.matches("safe-password-123", passwordHash));
		assertFalse(passwordHash.contains("safe-password-123"));
		assertEquals("Nguyễn Văn A", jdbcTemplate.queryForObject(
				"SELECT full_name FROM pending_registrations WHERE email = ?", String.class, "new.user@example.com"));
		assertEquals("0900000111", jdbcTemplate.queryForObject(
				"SELECT phone FROM pending_registrations WHERE email = ?", String.class, "new.user@example.com"));
		LocalDateTime expiresAt = jdbcTemplate.queryForObject(
				"SELECT expires_at FROM pending_registrations WHERE email = ?", LocalDateTime.class,
				"new.user@example.com");
		long minutes = Duration.between(LocalDateTime.now(ZoneOffset.UTC), expiresAt).toMinutes();
		assertTrue(minutes >= 9 && minutes <= 10, "OTP đăng ký phải hết hạn sau khoảng 10 phút, thực tế: " + minutes);
		verify(userRepository, never()).save(any(AppUser.class));
	}

	@Test
	void registerRejectsDuplicateExistingEmailAndPhone() {
		when(userRepository.existsByEmail("taken@example.com")).thenReturn(true);
		when(userRepository.existsByPhone("0900000222")).thenReturn(true);

		assertThrows(EmailAlreadyExistsException.class, () -> service.register(new RegisterRequest(
				"Taken", "taken@example.com", null, "safe-password-123")));
		assertThrows(EmailAlreadyExistsException.class, () -> service.register(new RegisterRequest(
				"Phone Taken", "other@example.com", "0900000222", "safe-password-123")));
		assertEquals(0, countPending());
	}

	@Test
	void registerRejectsDuplicatePendingEmailAndPhone() {
		service.register(new RegisterRequest("First", "first@example.com", "0900000333", "safe-password-123"));

		assertThrows(EmailAlreadyExistsException.class, () -> service.register(new RegisterRequest(
				"Second", "first@example.com", null, "safe-password-123")));
		assertThrows(EmailAlreadyExistsException.class, () -> service.register(new RegisterRequest(
				"Third", "third@example.com", "0900000333", "safe-password-123")));
		assertEquals(1, countPending());
	}

	@Test
	void verifyCreatesActiveCustomerAccountAndDeletesPendingRow() {
		service.register(new RegisterRequest("New Customer", "verify@example.com", "0900000444", "safe-password-123"));
		String otp = sentOtp();

		AppUser saved = service.verify(" Verify@Example.com ", otp);

		assertEquals("verify@example.com", saved.getEmail());
		assertEquals("New Customer", saved.getFullName());
		assertEquals("0900000444", saved.getPhone());
		assertTrue(saved.isEnabled());
		assertTrue(saved.getRoleCodes().contains("CUSTOMER"));
		assertTrue(passwordEncoder.matches("safe-password-123", saved.getPassword()));
		assertEquals(0, countPending());
		ArgumentCaptor<AppUser> captor = ArgumentCaptor.forClass(AppUser.class);
		verify(userRepository).save(captor.capture());
		assertEquals("verify@example.com", captor.getValue().getEmail());
	}

	@Test
	void verifyWithWrongOtpCountsAttemptAndDoesNotCreateUser() {
		service.register(new RegisterRequest("Wrong OTP", "wrong@example.com", null, "safe-password-123"));
		String otp = sentOtp();
		String wrongOtp = otp.equals("000000") ? "111111" : "000000";

		ApiException error = assertThrows(ApiException.class, () -> service.verify("wrong@example.com", wrongOtp));

		assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
		assertEquals("Mã OTP không hợp lệ hoặc đã hết hạn", error.getMessage());
		assertEquals(1, jdbcTemplate.queryForObject(
				"SELECT attempts FROM pending_registrations WHERE email = ?", Integer.class, "wrong@example.com"));
		verify(userRepository, never()).save(any(AppUser.class));
	}

	@Test
	void verifyRejectsAndDeletesExpiredOtp() {
		service.register(new RegisterRequest("Expired", "expired-reg@example.com", null, "safe-password-123"));
		String otp = sentOtp();
		jdbcTemplate.update("UPDATE pending_registrations SET expires_at = ? WHERE email = ?",
				Timestamp.valueOf(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1)), "expired-reg@example.com");

		ApiException error = assertThrows(ApiException.class,
				() -> service.verify("expired-reg@example.com", otp));

		assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
		assertEquals(0, countPending());
		verify(userRepository, never()).save(any(AppUser.class));
	}

	@Test
	void verifyLocksOutAfterTooManyWrongAttempts() {
		service.register(new RegisterRequest("Locked", "locked-reg@example.com", null, "safe-password-123"));
		String otp = sentOtp();
		jdbcTemplate.update("UPDATE pending_registrations SET attempts = 5 WHERE email = ?", "locked-reg@example.com");

		assertThrows(ApiException.class, () -> service.verify("locked-reg@example.com", otp));

		assertEquals(0, countPending());
		verify(userRepository, never()).save(any(AppUser.class));
	}

	@Test
	void verifyUnknownEmailIsRejected() {
		ApiException error = assertThrows(ApiException.class, () -> service.verify("nobody@example.com", "123456"));

		assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
		verify(userRepository, never()).save(any(AppUser.class));
	}

	@Test
	void resendIsThrottledWithinOneMinuteAndSendsNewOtpLater() {
		service.register(new RegisterRequest("Resend", "resend@example.com", null, "safe-password-123"));
		String firstOtp = sentOtp();

		service.resend("resend@example.com");
		verify(mailSender, times(1)).send(any(SimpleMailMessage.class));
		String hashAfterThrottle = jdbcTemplate.queryForObject(
				"SELECT otp_hash FROM pending_registrations WHERE email = ?", String.class, "resend@example.com");
		assertTrue(passwordEncoder.matches(firstOtp, hashAfterThrottle));

		jdbcTemplate.update("UPDATE pending_registrations SET updated_at = ? WHERE email = ?",
				Timestamp.valueOf(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(2)), "resend@example.com");
		service.resend("resend@example.com");

		assertEquals(2, sentOtps().size());
		String secondOtp = sentOtps().get(1);
		String hashAfterResend = jdbcTemplate.queryForObject(
				"SELECT otp_hash FROM pending_registrations WHERE email = ?", String.class, "resend@example.com");
		assertTrue(passwordEncoder.matches(secondOtp, hashAfterResend));
	}

	@Test
	void resendForUnknownPendingEmailDoesNothing() {
		service.resend("missing-pending@example.com");

		verify(mailSender, never()).send(any(SimpleMailMessage.class));
	}

	@Test
	void registerIsUnavailableWhenNoDeliveryMethodIsConfigured() {
		RegistrationService unconfigured = new RegistrationService(
				jdbcTemplate, userRepository, roleRepository, passwordEncoder, mailSender, false, false,
				"no-reply@lotte.local");

		ApiException error = assertThrows(ApiException.class, () -> unconfigured.register(new RegisterRequest(
				"No Mail", "nomail@example.com", null, "safe-password-123")));

		assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatus());
		assertEquals("Chưa cấu hình phương thức gửi mã OTP", error.getMessage());
		assertEquals(0, countPending());
	}

	private int countPending() {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM pending_registrations", Integer.class);
	}

	private java.util.List<String> sentOtps() {
		ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
		verify(mailSender, org.mockito.Mockito.atLeastOnce()).send(captor.capture());
		return captor.getAllValues().stream()
				.map(SimpleMailMessage::getText)
				.map(text -> {
					Matcher matcher = OTP_PATTERN.matcher(text == null ? "" : text);
					return matcher.find() ? matcher.group(1) : "";
				})
				.toList();
	}

	private String sentOtp() {
		ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
		verify(mailSender).send(captor.capture());
		String text = captor.getValue().getText();
		Matcher matcher = OTP_PATTERN.matcher(text == null ? "" : text);
		assertTrue(matcher.find(), "Email OTP phải chứa mã 6 chữ số: " + text);
		assertEquals("Mã xác nhận đăng ký tài khoản Lotte", captor.getValue().getSubject());
		return matcher.group(1);
	}
}
