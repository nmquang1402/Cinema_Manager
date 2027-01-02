package com.cinema.management.booking.expiry;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BookingExpiryService {

	private final JdbcTemplate jdbcTemplate;

	public BookingExpiryService(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@Transactional
	public void expireHolds() {
		jdbcTemplate.update("""
				UPDATE bookings SET status = 'EXPIRED', expires_at = NULL
				WHERE status = 'PENDING' AND expires_at <= UTC_TIMESTAMP()
				""");
		jdbcTemplate.update("""
				UPDATE payment_transactions
				SET status = 'CANCELLED'
				WHERE status = 'PENDING'
					AND booking_id IN (SELECT id FROM bookings WHERE status = 'EXPIRED')
				""");
		jdbcTemplate.update("""
				UPDATE showtime_seats
				SET status = 'AVAILABLE', active_booking_id = NULL, hold_expires_at = NULL
				WHERE status = 'HELD'
					AND active_booking_id IN (SELECT id FROM bookings WHERE status = 'EXPIRED')
				""");
	}

	public void expireBookingAndReleaseSeats(long bookingId) {
		jdbcTemplate.update("""
				UPDATE bookings SET status = 'EXPIRED', expires_at = NULL
				WHERE id = ? AND status = 'PENDING'
				""", bookingId);
		jdbcTemplate.update("""
				UPDATE showtime_seats
				SET status = 'AVAILABLE', active_booking_id = NULL, hold_expires_at = NULL
				WHERE active_booking_id = ? AND status = 'HELD'
				""", bookingId);
	}
}
