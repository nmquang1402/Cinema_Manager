package com.cinema.management.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.filter.OncePerRequestFilter;

import com.cinema.management.user.AppUser;
import com.cinema.management.user.UserRepository;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class UserStatusFilter extends OncePerRequestFilter {

	private final UserRepository userRepository;

	public UserStatusFilter(UserRepository userRepository) {
		this.userRepository = userRepository;
	}

	@Override
	protected void doFilterInternal(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain filterChain) throws ServletException, IOException {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication != null && authentication.isAuthenticated()
				&& authentication.getPrincipal() instanceof AppUser authenticatedUser) {
			UserDetails currentUser = userRepository.findById(authenticatedUser.getId()).orElse(null);
			if (currentUser == null || !currentUser.isEnabled()) {
				SecurityContextHolder.clearContext();
				if (request.getSession(false) != null) {
					request.getSession(false).invalidate();
				}
				response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
				response.setCharacterEncoding(StandardCharsets.UTF_8.name());
				response.setContentType(MediaType.APPLICATION_JSON_VALUE);
				response.getWriter().write("{\"message\":\"Tài khoản đã bị khóa hoặc không còn tồn tại\"}");
				return;
			}
			UsernamePasswordAuthenticationToken refreshed = new UsernamePasswordAuthenticationToken(
					currentUser, null, currentUser.getAuthorities());
			refreshed.setDetails(authentication.getDetails());
			SecurityContextHolder.getContext().setAuthentication(refreshed);
		}
		filterChain.doFilter(request, response);
	}
}
