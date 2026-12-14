package com.cinema.management.auth;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class SessionExpiryFilterTest {

	@AfterEach
	void clearSecurityContext() {
		SecurityContextHolder.clearContext();
	}

	@Test
	void invalidatesSessionAtOrAfterStoredExpiry() throws Exception {
		Instant expiry = Instant.parse("2026-01-15T17:00:00Z");
		Clock clock = Clock.fixed(expiry, ZoneOffset.UTC);
		MockHttpSession session = new MockHttpSession();
		session.setAttribute(SessionExpiryFilter.SESSION_EXPIRY_ATTRIBUTE, expiry);
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setSession(session);
		MockHttpServletResponse response = new MockHttpServletResponse();
		SecurityContextHolder.getContext().setAuthentication(
				UsernamePasswordAuthenticationToken.authenticated(
						"user@example.com",
						"password",
						List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));
		AtomicBoolean chainInvoked = new AtomicBoolean();

		new SessionExpiryFilter(clock).doFilter(request, response, (servletRequest, servletResponse) -> {
			chainInvoked.set(true);
			assertNull(SecurityContextHolder.getContext().getAuthentication());
		});

		assertTrue(session.isInvalid());
		assertTrue(chainInvoked.get());
		assertNull(SecurityContextHolder.getContext().getAuthentication());
	}

	@Test
	void leavesSessionValidBeforeStoredExpiry() throws Exception {
		Instant expiry = Instant.parse("2026-01-15T17:00:00Z");
		Clock clock = Clock.fixed(expiry.minusMillis(1), ZoneOffset.UTC);
		MockHttpSession session = new MockHttpSession();
		session.setAttribute(SessionExpiryFilter.SESSION_EXPIRY_ATTRIBUTE, expiry);
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setSession(session);
		AtomicBoolean chainInvoked = new AtomicBoolean();

		new SessionExpiryFilter(clock).doFilter(request, new MockHttpServletResponse(),
				(servletRequest, servletResponse) -> chainInvoked.set(true));

		assertFalse(session.isInvalid());
		assertTrue(chainInvoked.get());
	}
}
