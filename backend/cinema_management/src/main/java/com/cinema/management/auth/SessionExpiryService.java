package com.cinema.management.auth;

import java.time.Duration;
import java.time.Instant;

import org.springframework.stereotype.Service;

@Service
public class SessionExpiryService {

	private static final Duration SESSION_LIFETIME = Duration.ofHours(1);

	public Instant expirationFor(Instant authenticatedAt) {
		return authenticatedAt.plus(SESSION_LIFETIME);
	}
}
