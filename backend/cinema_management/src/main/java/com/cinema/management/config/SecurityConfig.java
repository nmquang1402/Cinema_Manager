package com.cinema.management.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

import com.cinema.management.auth.SessionExpiryFilter;
import com.cinema.management.user.UserRepository;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;

@Configuration
public class SecurityConfig {

	@Bean
	PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

	@Bean
	Clock sessionClock() {
		return Clock.systemUTC();
	}

	@Bean
	UserDetailsService userDetailsService(UserRepository userRepository) {
		return identifier -> userRepository.findByEmail(identifier.toLowerCase(java.util.Locale.ROOT))
				.or(() -> userRepository.findByPhone(identifier))
				.orElseThrow(() -> new org.springframework.security.core.userdetails.UsernameNotFoundException(
						"Không tìm thấy tài khoản"));
	}

	@Bean
	AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
		return configuration.getAuthenticationManager();
	}

	@Bean
	SecurityContextRepository securityContextRepository() {
		return new HttpSessionSecurityContextRepository();
	}

	@Bean
	SecurityFilterChain securityFilterChain(
			HttpSecurity http,
			SecurityContextRepository securityContextRepository,
			UserRepository userRepository,
			Clock sessionClock) throws Exception {
		CookieCsrfTokenRepository csrfRepository = CookieCsrfTokenRepository.withHttpOnlyFalse();
		CsrfTokenRequestAttributeHandler csrfRequestHandler = new CsrfTokenRequestAttributeHandler();
		http
				.csrf(csrf -> csrf
						.csrfTokenRepository(csrfRepository)
						.csrfTokenRequestHandler(csrfRequestHandler)
						.ignoringRequestMatchers("/api/payments/momo/ipn", "/api/payments/zalopay/callback",
								"/api/payments/sepay/webhook"))
				.securityContext(context -> context.securityContextRepository(securityContextRepository))
				.authorizeHttpRequests(authorize -> authorize
						.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
						.requestMatchers("/api/auth/csrf", "/api/auth/register", "/api/auth/register/**",
								"/api/auth/login", "/api/auth/password-reset/**", "/api/payments/momo/ipn",
								"/api/payments/zalopay/callback", "/api/payments/sepay/webhook",
								"/actuator/health", "/uploads/**")
						.permitAll()
						.requestMatchers(HttpMethod.GET, "/api/customer/movies", "/api/customer/showtimes",
								"/api/customer/showtimes/*/seats", "/api/customer/cinemas")
						.permitAll()
						.requestMatchers("/api/customer/**").hasRole("CUSTOMER")
						.requestMatchers("/api/staff/**").hasAnyRole("STAFF", "ADMIN")
						.requestMatchers("/api/admin/**").hasRole("ADMIN")
						.anyRequest().authenticated())
				.exceptionHandling(exceptions -> exceptions.authenticationEntryPoint((request, response, exception) ->
						writeUnauthorized(response))
						.accessDeniedHandler((request, response, exception) -> writeForbidden(response)))
				.formLogin(form -> form.disable())
				.httpBasic(basic -> basic.disable());
		http.addFilterBefore(new UserStatusFilter(userRepository), AuthorizationFilter.class);
		http.addFilterBefore(new SessionExpiryFilter(sessionClock), UserStatusFilter.class);
		return http.build();
	}

	private static void writeUnauthorized(HttpServletResponse response) throws IOException {
		response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.getWriter().write("{\"message\":\"Vui lòng đăng nhập\"}");
	}

	private static void writeForbidden(HttpServletResponse response) throws IOException {
		response.setStatus(HttpServletResponse.SC_FORBIDDEN);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.getWriter().write("{\"message\":\"Bạn không có quyền thực hiện thao tác này\"}");
	}
}
