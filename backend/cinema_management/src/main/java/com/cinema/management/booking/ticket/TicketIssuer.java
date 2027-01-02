package com.cinema.management.booking.ticket;

import java.security.SecureRandom;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class TicketIssuer {

	private static final SecureRandom RANDOM = new SecureRandom();
	private final JdbcTemplate jdbcTemplate;

	public TicketIssuer(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	public void issueBookingTickets(long bookingId) {
		jdbcTemplate.update("UPDATE bookings SET status = 'BOOKED', expires_at = NULL WHERE id = ?", bookingId);
		jdbcTemplate.update("""
				UPDATE showtime_seats SET status = 'BOOKED', hold_expires_at = NULL
				WHERE active_booking_id = ? AND status = 'HELD'
				""", bookingId);
		List<Long> bookingSeatIds = jdbcTemplate.queryForList(
				"SELECT id FROM booking_seats WHERE booking_id = ?", Long.class, bookingId);
		for (Long bookingSeatId : bookingSeatIds) {
			jdbcTemplate.update("""
					INSERT INTO tickets (ticket_code, booking_seat_id, current_owner_id)
					SELECT ?, bs.id, b.user_id
					FROM booking_seats bs JOIN bookings b ON b.id = bs.booking_id
					WHERE bs.id = ?
					""", newTicketCode(), bookingSeatId);
		}
	}

	private static String newTicketCode() {
		byte[] random = new byte[10];
		RANDOM.nextBytes(random);
		return "TK-" + java.util.HexFormat.of().withUpperCase().formatHex(random);
	}
}
