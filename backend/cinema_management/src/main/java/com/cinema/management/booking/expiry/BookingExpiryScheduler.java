package com.cinema.management.booking.expiry;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.booking.expiry-scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class BookingExpiryScheduler {

	private final BookingExpiryService bookingExpiryService;

	public BookingExpiryScheduler(BookingExpiryService bookingExpiryService) {
		this.bookingExpiryService = bookingExpiryService;
	}

	@Scheduled(fixedDelayString = "${app.booking.expiry-scheduler-delay-ms:30000}")
	public void expireHolds() {
		bookingExpiryService.expireHolds();
	}
}
