package com.cinema.management.auth;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import org.springframework.stereotype.Service;

@Service
public class SessionExpiryService {

	private static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

	public Instant expirationFor(Instant authenticatedAt) {
		LocalDate nextLocalDate = authenticatedAt.atZone(VIETNAM_ZONE).toLocalDate().plusDays(1);
		return nextLocalDate.atStartOfDay(VIETNAM_ZONE).toInstant();
	}
}
