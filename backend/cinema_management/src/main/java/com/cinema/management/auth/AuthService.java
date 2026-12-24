package com.cinema.management.auth;

import java.util.Locale;

import org.springframework.stereotype.Service;

import com.cinema.management.auth.AuthDtos.UserResponse;
import com.cinema.management.user.AppUser;

@Service
public class AuthService {

	public UserResponse toResponse(AppUser user) {
		return new UserResponse(
				user.getId(),
				user.getFullName(),
				user.getEmail(),
				user.getPhone(),
				user.getRoleCodes(),
				user.getCreatedAt());
	}

	public static String normalizeEmail(String email) {
		return email.trim().toLowerCase(Locale.ROOT);
	}

	public static String normalizeLoginIdentifier(String identifier) {
		String value = identifier.trim();
		return value.contains("@") ? value.toLowerCase(Locale.ROOT) : value;
	}
}
