package com.cinema.management.auth;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.cinema.management.auth.AuthDtos.RegistrationPendingResponse;
import com.cinema.management.auth.AuthDtos.RegisterRequest;
import com.cinema.management.common.ApiException;
import com.cinema.management.user.AppRole;
import com.cinema.management.user.AppUser;
import com.cinema.management.user.RoleRepository;
import com.cinema.management.user.UserRepository;

@Service
public class RegistrationService {

	private static final Logger logger = LoggerFactory.getLogger(RegistrationService.class);
	private static final SecureRandom RANDOM = new SecureRandom();
	private static final int OTP_TTL_MINUTES = 10;
	private static final int MAX_ATTEMPTS = 5;

	private final JdbcTemplate jdbcTemplate;
	private final UserRepository userRepository;
	private final RoleRepository roleRepository;
	private final PasswordEncoder passwordEncoder;
	private final JavaMailSender mailSender;
	private final boolean mailEnabled;
	private final boolean otpLogEnabled;
	private final String mailFrom;

	public RegistrationService(
			JdbcTemplate jdbcTemplate,
			UserRepository userRepository,
			RoleRepository roleRepository,
			PasswordEncoder passwordEncoder,
			JavaMailSender mailSender,
			@Value("${app.mail.enabled:false}") boolean mailEnabled,
			@Value("${app.auth.otp-log-enabled:false}") boolean otpLogEnabled,
			@Value("${app.mail.from:no-reply@lotte.local}") String mailFrom) {
		this.jdbcTemplate = jdbcTemplate;
		this.userRepository = userRepository;
		this.roleRepository = roleRepository;
		this.passwordEncoder = passwordEncoder;
		this.mailSender = mailSender;
		this.mailEnabled = mailEnabled;
		this.otpLogEnabled = otpLogEnabled;
		this.mailFrom = mailFrom;
	}

	@Transactional
	public RegistrationPendingResponse register(RegisterRequest request) {
		requireDeliveryConfigured();
		String email = AuthService.normalizeEmail(request.email());
		String fullName = request.fullName().trim();
		String phone = request.phone() == null || request.phone().isBlank()
				? null
				: request.phone().trim();

		if (userRepository.existsByEmail(email) || pendingByEmail(email)) {
			throw new EmailAlreadyExistsException();
		}
		if (phone != null && (userRepository.existsByPhone(phone) || pendingByPhone(phone, email))) {
			throw new EmailAlreadyExistsException("Số điện thoại này đã được đăng ký");
		}

		LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
		String otp = generateOtp();
		jdbcTemplate.update("""
				INSERT INTO pending_registrations
					(email, full_name, phone, password_hash, otp_hash, expires_at, attempts, updated_at)
				VALUES (?, ?, ?, ?, ?, ?, 0, ?)
				""",
				email, fullName, phone, passwordEncoder.encode(request.password()),
				passwordEncoder.encode(otp), now.plusMinutes(OTP_TTL_MINUTES), now);
		deliver(email, otp);
		return new RegistrationPendingResponse(
				email,
				"Hãy nhập mã OTP đã gửi tới " + email + " để hoàn tất đăng ký");
	}

	@Transactional
	public void resend(String rawEmail) {
		requireDeliveryConfigured();
		String email = AuthService.normalizeEmail(rawEmail);
		PendingRegistration pending;
		try {
			pending = findPending(email, false);
		} catch (EmptyResultDataAccessException exception) {
			return;
		}
		LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
		if (pending.updatedAt().isAfter(now.minusMinutes(1))) {
			return;
		}
		String otp = generateOtp();
		jdbcTemplate.update("""
				UPDATE pending_registrations
				SET otp_hash = ?, expires_at = ?, attempts = 0, updated_at = ?
				WHERE email = ?
				""",
				passwordEncoder.encode(otp), now.plusMinutes(OTP_TTL_MINUTES), now, email);
		deliver(email, otp);
	}

	@Transactional(noRollbackFor = ApiException.class)
	public AppUser verify(String rawEmail, String otp) {
		String email = AuthService.normalizeEmail(rawEmail);
		PendingRegistration pending;
		try {
			pending = findPending(email, true);
		} catch (EmptyResultDataAccessException exception) {
			throw invalidOtp();
		}
		LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
		if (pending.expiresAt().isBefore(now) || pending.attempts() >= MAX_ATTEMPTS) {
			deletePending(email);
			throw invalidOtp();
		}
		if (!passwordEncoder.matches(otp, pending.otpHash())) {
			jdbcTemplate.update("UPDATE pending_registrations SET attempts = attempts + 1 WHERE email = ?", email);
			throw invalidOtp();
		}
		if (userRepository.existsByEmail(email)) {
			deletePending(email);
			throw new EmailAlreadyExistsException();
		}

		AppRole customerRole = roleRepository.findByRoleCode("CUSTOMER")
				.orElseGet(() -> roleRepository.save(new AppRole("CUSTOMER", "Khách hàng")));
		AppUser user = new AppUser(
				email,
				pending.fullName(),
				pending.phone(),
				pending.passwordHash());
		user.addRole(customerRole);
		AppUser saved = userRepository.save(user);
		deletePending(email);
		return saved;
	}

	private PendingRegistration findPending(String email, boolean forUpdate) {
		String lock = forUpdate ? " FOR UPDATE" : "";
		return jdbcTemplate.queryForObject("""
				SELECT full_name, phone, password_hash, otp_hash, expires_at, attempts, updated_at
				FROM pending_registrations
				WHERE email = ?%s
				""".formatted(lock),
				(result, row) -> new PendingRegistration(
						result.getString("full_name"),
						result.getString("phone"),
						result.getString("password_hash"),
						result.getString("otp_hash"),
						result.getTimestamp("expires_at").toLocalDateTime(),
						result.getInt("attempts"),
						result.getTimestamp("updated_at").toLocalDateTime()),
				email);
	}

	private boolean pendingByEmail(String email) {
		return jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM pending_registrations WHERE email = ?", Integer.class, email) > 0;
	}

	private boolean pendingByPhone(String phone, String email) {
		return jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM pending_registrations WHERE phone = ? AND email <> ?",
				Integer.class, phone, email) > 0;
	}

	private void deletePending(String email) {
		jdbcTemplate.update("DELETE FROM pending_registrations WHERE email = ?", email);
	}

	private void requireDeliveryConfigured() {
		if (!mailEnabled && !otpLogEnabled) {
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Chưa cấu hình phương thức gửi mã OTP");
		}
	}

	private void deliver(String email, String otp) {
		if (!mailEnabled) {
			if (otpLogEnabled) {
				logger.info("Development registration OTP: {}", otp);
			}
			return;
		}
		SimpleMailMessage message = new SimpleMailMessage();
		message.setFrom(mailFrom);
		message.setTo(email);
		message.setSubject("Mã xác nhận đăng ký tài khoản Lotte");
		message.setText("Mã OTP đăng ký tài khoản của bạn là " + otp
				+ ". Mã có hiệu lực trong " + OTP_TTL_MINUTES
				+ " phút. Nếu bạn không thực hiện đăng ký, hãy bỏ qua email này.");
		try {
			mailSender.send(message);
		} catch (MailException exception) {
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Không thể gửi email OTP lúc này");
		}
	}

	private static String generateOtp() {
		return String.format(Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
	}

	private static ApiException invalidOtp() {
		return new ApiException(HttpStatus.BAD_REQUEST, "Mã OTP không hợp lệ hoặc đã hết hạn");
	}

	private record PendingRegistration(
			String fullName,
			String phone,
			String passwordHash,
			String otpHash,
			LocalDateTime expiresAt,
			int attempts,
			LocalDateTime updatedAt) {
	}
}
