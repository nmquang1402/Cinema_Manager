package com.cinema.management.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;

import org.junit.jupiter.api.Test;

class SessionExpiryServiceTest {

	private final SessionExpiryService service = new SessionExpiryService();

	@Test
	void expiresOneHourAfterLogin() {
		assertEquals(
				Instant.parse("2026-01-15T17:59:00Z"),
				service.expirationFor(Instant.parse("2026-01-15T16:59:00Z")));
	}

	@Test
	void expiresOneHourAfterLoginAcrossVietnamMidnight() {
		assertEquals(
				Instant.parse("2026-01-15T18:00:00Z"),
				service.expirationFor(Instant.parse("2026-01-15T17:00:00Z")));
	}
}
