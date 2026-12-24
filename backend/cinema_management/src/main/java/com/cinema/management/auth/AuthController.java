package com.cinema.management.auth;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.cinema.management.auth.AuthDtos.LoginRequest;
import com.cinema.management.auth.AuthDtos.RegisterRequest;
import com.cinema.management.auth.AuthDtos.RegistrationPendingResponse;
import com.cinema.management.auth.AuthDtos.ResendRegistrationRequest;
import com.cinema.management.auth.AuthDtos.UserResponse;
import com.cinema.management.auth.AuthDtos.VerifyRegistrationRequest;
import com.cinema.management.user.AppUser;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

	private final AuthService authService;
	private final RegistrationService registrationService;
	private final AuthenticationManager authenticationManager;
	private final SecurityContextRepository securityContextRepository;
	private final SessionExpiryService sessionExpiryService;
	private final Clock clock;
	private final SecurityContextLogoutHandler logoutHandler = new SecurityContextLogoutHandler();

	public AuthController(
			AuthService authService,
			RegistrationService registrationService,
			AuthenticationManager authenticationManager,
			SecurityContextRepository securityContextRepository,
			SessionExpiryService sessionExpiryService,
			Clock clock) {
		this.authService = authService;
		this.registrationService = registrationService;
		this.authenticationManager = authenticationManager;
		this.securityContextRepository = securityContextRepository;
		this.sessionExpiryService = sessionExpiryService;
		this.clock = clock;
	}

	@GetMapping("/csrf")
	public Map<String, String> csrf(CsrfToken csrfToken) {
		return Map.of("token", csrfToken.getToken());
	}

	@PostMapping("/register")
	public ResponseEntity<RegistrationPendingResponse> register(@Valid @RequestBody RegisterRequest request) {
		return ResponseEntity.accepted().body(registrationService.register(request));
	}

	@PostMapping("/register/verify")
	public ResponseEntity<Map<String, String>> verifyRegistration(
			@Valid @RequestBody VerifyRegistrationRequest request) {
		AppUser user = registrationService.verify(request.email(), request.otp());
		return ResponseEntity.ok(Map.of(
				"message", "Xác thực email thành công. Bạn có thể đăng nhập.",
				"email", user.getEmail()));
	}

	@PostMapping("/register/resend")
	public ResponseEntity<Map<String, String>> resendRegistrationOtp(
			@Valid @RequestBody ResendRegistrationRequest request) {
		registrationService.resend(request.email());
		return ResponseEntity.accepted().body(Map.of(
				"message", "Nếu thông tin đăng ký còn hiệu lực, mã OTP mới sẽ được gửi trong giây lát"));
	}

	@PostMapping("/login")
	public ResponseEntity<?> login(
			@Valid @RequestBody LoginRequest request,
			HttpServletRequest httpRequest,
			HttpServletResponse httpResponse) {
		try {
			Authentication authentication = authenticationManager.authenticate(
					new UsernamePasswordAuthenticationToken(
							AuthService.normalizeLoginIdentifier(request.email()), request.password()));
			SecurityContext context = SecurityContextHolder.createEmptyContext();
			context.setAuthentication(authentication);
			SecurityContextHolder.setContext(context);
			Instant authenticatedAt = clock.instant();
			var session = httpRequest.getSession(true);
			httpRequest.changeSessionId();
			session.setAttribute(
					SessionExpiryFilter.SESSION_EXPIRY_ATTRIBUTE,
					sessionExpiryService.expirationFor(authenticatedAt));
			securityContextRepository.saveContext(context, httpRequest, httpResponse);
			AppUser user = (AppUser) authentication.getPrincipal();
			return ResponseEntity.ok(authService.toResponse(user));
		} catch (AuthenticationException exception) {
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
					.body(Map.of("message", "Email, mật khẩu không chính xác hoặc tài khoản đã bị khóa"));
		}
	}

	@GetMapping("/me")
	public UserResponse me(Authentication authentication) {
		return authService.toResponse((AppUser) authentication.getPrincipal());
	}

	@PostMapping("/logout")
	public ResponseEntity<Void> logout(
			Authentication authentication,
			HttpServletRequest request,
			HttpServletResponse response) {
		logoutHandler.logout(request, response, authentication);
		return ResponseEntity.noContent().build();
	}
}
