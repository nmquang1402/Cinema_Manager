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
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.cinema.management.common.ApiException;
import com.cinema.management.user.UserRepository;

import org.springframework.jdbc.core.JdbcTemplate;

@Service
public class PasswordResetService {

	private static final Logger logger = LoggerFactory.getLogger(PasswordResetService.class);
	private static final SecureRandom RANDOM = new SecureRandom();

	private final JdbcTemplate jdbcTemplate;
	private final UserRepository userRepository;
	private final PasswordEncoder passwordEncoder;
	private final JavaMailSender mailSender;
	private final boolean mailEnabled;
	private final boolean otpLogEnabled;
	private final String mailFrom;

	public PasswordResetService(
			JdbcTemplate jdbcTemplate,
			UserRepository userRepository,
			PasswordEncoder passwordEncoder,
			JavaMailSender mailSender,
			@Value("${app.mail.enabled:false}") boolean mailEnabled,
			@Value("${app.auth.otp-log-enabled:false}") boolean otpLogEnabled,
			@Value("${app.mail.from:no-reply@lotte.local}") String mailFrom) {
		this.jdbcTemplate = jdbcTemplate;
		this.userRepository = userRepository;
		this.passwordEncoder = passwordEncoder;
		this.mailSender = mailSender;
		this.mailEnabled = mailEnabled;
		this.otpLogEnabled = otpLogEnabled;
		this.mailFrom = mailFrom;
	}

	@Transactional
	public void request(String rawEmail) {
		if (!mailEnabled && !otpLogEnabled) {
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Chưa cấu hình phương thức gửi mã OTP");
		}
		String email = rawEmail.trim().toLowerCase(Locale.ROOT);
		if (!userRepository.existsByEmail(email)) {
			return;
		}
		LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
		if (jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM password_reset_otps
				WHERE email = ? AND updated_at > ?
				""", Integer.class, email, now.minusMinutes(1)) > 0) {
			return;
		}

		String otp = String.format(Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
		LocalDateTime expiresAt = now.plusMinutes(3);
		String otpHash = passwordEncoder.encode(otp);
		jdbcTemplate.update("""
				INSERT INTO password_reset_otps (email, otp_hash, expires_at, attempts, updated_at)
				VALUES (?, ?, ?, 0, ?)
				ON DUPLICATE KEY UPDATE otp_hash = ?, expires_at = ?, attempts = 0, updated_at = ?
				""",
				email, otpHash, expiresAt, now, otpHash, expiresAt, now);
		deliver(email, otp);
	}

	@Transactional(noRollbackFor = ApiException.class)
	public void confirm(String rawEmail, String otp, String newPassword) {
		String email = rawEmail.trim().toLowerCase(Locale.ROOT);
		ResetOtp reset;
		try {
			reset = jdbcTemplate.queryForObject("""
					SELECT otp_hash, expires_at, attempts
					FROM password_reset_otps
					WHERE email = ?
					FOR UPDATE
					""", (result, row) -> new ResetOtp(
					result.getString("otp_hash"),
					result.getTimestamp("expires_at").toLocalDateTime(),
					result.getInt("attempts")), email);
		} catch (EmptyResultDataAccessException exception) {
			throw invalidOtp();
		}

		if (reset.expiresAt().isBefore(LocalDateTime.now(ZoneOffset.UTC)) || reset.attempts() >= 5) {
			jdbcTemplate.update("DELETE FROM password_reset_otps WHERE email = ?", email);
			throw invalidOtp();
		}
		if (!passwordEncoder.matches(otp, reset.otpHash())) {
			jdbcTemplate.update("UPDATE password_reset_otps SET attempts = attempts + 1 WHERE email = ?", email);
			throw invalidOtp();
		}

		int updated = jdbcTemplate.update(
				"UPDATE users SET password = ? WHERE email = ?",
				passwordEncoder.encode(newPassword), email);
		if (updated != 1) {
			throw invalidOtp();
		}
		jdbcTemplate.update("DELETE FROM password_reset_otps WHERE email = ?", email);
	}

	private void deliver(String email, String otp) {
		if (!mailEnabled) {
			if (otpLogEnabled) {
				logger.info("Development password reset OTP: {}", otp);
			}
			return;
		}

		SimpleMailMessage message = new SimpleMailMessage();
		message.setFrom(mailFrom);
		message.setTo(email);
		message.setSubject("Mã xác nhận đặt lại mật khẩu Lotte");
		message.setText("Mã OTP của bạn là " + otp + ". Mã có hiệu lực trong 3 phút.");
		try {
			mailSender.send(message);
		} catch (MailException exception) {
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Không thể gửi email OTP lúc này");
		}
	}

	private static ApiException invalidOtp() {
		return new ApiException(HttpStatus.BAD_REQUEST, "Mã OTP không hợp lệ hoặc đã hết hạn");
	}

	private record ResetOtp(String otpHash, LocalDateTime expiresAt, int attempts) {
	}
}
