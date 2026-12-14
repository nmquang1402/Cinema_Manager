package com.cinema.management.auth;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

public class SessionExpiryFilter extends OncePerRequestFilter {

	public static final String SESSION_EXPIRY_ATTRIBUTE = "SESSION_EXPIRY_INSTANT";

	private final Clock clock;

	public SessionExpiryFilter(Clock clock) {
		this.clock = clock;
	}

	@Override
	protected void doFilterInternal(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain filterChain) throws ServletException, IOException {
		HttpSession session = request.getSession(false);
		if (session != null) {
			Object expiryAttribute = session.getAttribute(SESSION_EXPIRY_ATTRIBUTE);
			if (expiryAttribute instanceof Instant expiry && !clock.instant().isBefore(expiry)) {
				session.invalidate();
				SecurityContextHolder.clearContext();
			}
		}
		filterChain.doFilter(request, response);
	}
}
