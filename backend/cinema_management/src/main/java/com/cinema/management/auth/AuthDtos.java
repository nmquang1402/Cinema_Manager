package com.cinema.management.auth;

import java.time.Instant;
import java.util.Set;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class AuthDtos {

	private AuthDtos() {
	}

	public record RegisterRequest(
			@NotBlank(message = "Vui lòng nhập họ tên")
			@Size(max = 100, message = "Họ tên không được vượt quá 100 ký tự")
			String fullName,
			@NotBlank(message = "Vui lòng nhập email")
			@Email(message = "Email không hợp lệ")
			@Size(max = 190, message = "Email quá dài")
			String email,
			@Size(max = 20, message = "Số điện thoại không được vượt quá 20 ký tự")
			String phone,
			@NotBlank(message = "Vui lòng nhập mật khẩu")
			@Size(min = 8, max = 72, message = "Mật khẩu phải có từ 8 đến 72 ký tự")
			String password) {
	}

	public record LoginRequest(
			@NotBlank(message = "Vui lòng nhập email hoặc số điện thoại")
			String email,
			@NotBlank(message = "Vui lòng nhập mật khẩu")
			String password) {
	}

	public record UserResponse(
			Long id,
			String fullName,
			String email,
			String phone,
			Set<String> roles,
			Instant createdAt) {
	}

	public record RegistrationPendingResponse(
			String email,
			String message) {
	}

	public record VerifyRegistrationRequest(
			@NotBlank(message = "Vui lòng nhập email")
			@Email(message = "Email không hợp lệ")
			@Size(max = 190, message = "Email quá dài")
			String email,
			@NotBlank(message = "Vui lòng nhập mã OTP")
			@Size(min = 6, max = 6, message = "Mã OTP phải gồm 6 chữ số")
			@Pattern(regexp = "\\d{6}", message = "Mã OTP phải gồm 6 chữ số")
			String otp) {
	}

	public record ResendRegistrationRequest(
			@NotBlank(message = "Vui lòng nhập email")
			@Email(message = "Email không hợp lệ")
			@Size(max = 190, message = "Email quá dài")
			String email) {
	}
}
