package com.cinema.management.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class PasswordResetDtos {

	private PasswordResetDtos() {
	}

	public record Request(
			@NotBlank(message = "Vui lòng nhập email")
			@Email(message = "Email không hợp lệ")
			@Size(max = 190, message = "Email quá dài")
			String email) {
	}

	public record Confirm(
			@NotBlank(message = "Vui lòng nhập email")
			@Email(message = "Email không hợp lệ")
			@Size(max = 190, message = "Email quá dài")
			String email,
			@NotBlank(message = "Vui lòng nhập mã OTP")
			@Size(min = 6, max = 6, message = "Mã OTP phải gồm 6 chữ số")
			@Pattern(regexp = "\\d{6}", message = "Mã OTP phải gồm 6 chữ số")
			String otp,
			@NotBlank(message = "Vui lòng nhập mật khẩu mới")
			@Size(min = 8, max = 72, message = "Mật khẩu phải có từ 8 đến 72 ký tự")
			String newPassword) {
	}
}
