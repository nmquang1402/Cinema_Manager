package com.cinema.management.booking;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.booking.expiry-scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class BookingExpiryScheduler {

	private final BookingService bookingService;

	public BookingExpiryScheduler(BookingService bookingService) {
		this.bookingService = bookingService;
	}

	@Scheduled(fixedDelayString = "${app.booking.expiry-scheduler-delay-ms:30000}")
	public void expireHolds() {
		bookingService.expireHolds();
	}
}
