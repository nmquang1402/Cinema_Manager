package com.cinema.management.auth;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.cinema.management.auth.PasswordResetDtos.Confirm;
import com.cinema.management.auth.PasswordResetDtos.Request;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/auth/password-reset")
public class PasswordResetController {

	private final PasswordResetService passwordResetService;

	public PasswordResetController(PasswordResetService passwordResetService) {
		this.passwordResetService = passwordResetService;
	}

	@PostMapping("/request")
	public ResponseEntity<Map<String, String>> request(@Valid @RequestBody Request request) {
		passwordResetService.request(request.email());
		return ResponseEntity.accepted().body(Map.of(
				"message", "Nếu email đã đăng ký, mã OTP sẽ được gửi trong giây lát"));
	}

	@PostMapping("/confirm")
	public ResponseEntity<Map<String, String>> confirm(@Valid @RequestBody Confirm request) {
		passwordResetService.confirm(request.email(), request.otp(), request.newPassword());
		return ResponseEntity.ok(Map.of("message", "Đặt lại mật khẩu thành công"));
	}
}
