package com.cinema.management.auth;

import java.util.Locale;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.cinema.management.auth.AuthDtos.RegisterRequest;
import com.cinema.management.auth.AuthDtos.UserResponse;
import com.cinema.management.user.AppRole;
import com.cinema.management.user.AppUser;
import com.cinema.management.user.RoleRepository;
import com.cinema.management.user.UserRepository;

@Service
public class AuthService {

	private final UserRepository userRepository;
	private final RoleRepository roleRepository;
	private final PasswordEncoder passwordEncoder;

	public AuthService(
			UserRepository userRepository,
			RoleRepository roleRepository,
			PasswordEncoder passwordEncoder) {
		this.userRepository = userRepository;
		this.roleRepository = roleRepository;
		this.passwordEncoder = passwordEncoder;
	}

	@Transactional
	public UserResponse register(RegisterRequest request) {
		String email = normalizeEmail(request.email());
		if (userRepository.existsByEmail(email)) {
			throw new EmailAlreadyExistsException();
		}
		String phone = request.phone() == null || request.phone().isBlank()
				? null
				: request.phone().trim();
		if (phone != null && userRepository.existsByPhone(phone)) {
			throw new EmailAlreadyExistsException("Số điện thoại này đã được đăng ký");
		}

		AppRole customerRole = roleRepository.findByRoleCode("CUSTOMER")
				.orElseGet(() -> roleRepository.save(new AppRole("CUSTOMER", "Khách hàng")));
		AppUser user = new AppUser(
				email,
				request.fullName().trim(),
				phone,
				passwordEncoder.encode(request.password()));
		user.addRole(customerRole);
		return toResponse(userRepository.save(user));
	}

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
