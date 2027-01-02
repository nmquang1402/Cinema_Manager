package com.cinema.management.booking.customer;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.cinema.management.booking.support.BookingSupport;
import com.cinema.management.booking.support.SeatHoldService;
import com.cinema.management.common.ApiException;
import com.cinema.management.common.CinemaDtos.BookingRequest;

@Service
public class CustomerBookingService {

	private final JdbcTemplate jdbcTemplate;
	private final SeatHoldService seatHoldService;

	public CustomerBookingService(JdbcTemplate jdbcTemplate, SeatHoldService seatHoldService) {
		this.jdbcTemplate = jdbcTemplate;
		this.seatHoldService = seatHoldService;
	}

	@Transactional
	public Map<String, Object> createBooking(long userId, BookingRequest request) {
		seatHoldService.ensureUniqueSeatIds(request.seatIds());
		Map<String, Object> showtime = seatHoldService.lockShowtime(request.showtimeId());
		if (!"SCHEDULED".equals(showtime.get("status"))
				|| !"ACTIVE".equals(showtime.get("auditorium_status"))
				|| !"ACTIVE".equals(showtime.get("cinema_status"))
				|| !BookingSupport.localTime(showtime.get("starts_at")).isAfter(BookingSupport.now())) {
			throw new ApiException(HttpStatus.CONFLICT, "Suất chiếu không còn nhận đặt vé");
		}

		List<Map<String, Object>> seats = seatHoldService.lockSeatsForShowtime(
				request.showtimeId(), request.seatIds());
		SeatHoldService.SeatPricing pricing = seatHoldService.priceSeats(seats, showtime);

		LocalDateTime expiresAt = BookingSupport.now().plusMinutes(10);
		String bookingCode = "LM-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
		long totalAmount = pricing.totalAmount();
		KeyHolder key = new GeneratedKeyHolder();
		jdbcTemplate.update(connection -> {
			var statement = connection.prepareStatement("""
					INSERT INTO bookings
						(booking_code, user_id, showtime_id, status, total_amount_vnd, expires_at)
					VALUES (?, ?, ?, 'PENDING', ?, ?)
					""", java.sql.Statement.RETURN_GENERATED_KEYS);
			statement.setString(1, bookingCode);
			statement.setLong(2, userId);
			statement.setLong(3, request.showtimeId());
			statement.setLong(4, totalAmount);
			statement.setObject(5, expiresAt);
			return statement;
		}, key);
		long bookingId = BookingSupport.id(key);

		seatHoldService.holdSeats(bookingId, request.showtimeId(), seats, pricing.seatPrices(), expiresAt);
		return booking(userId, bookingId);
	}

	public List<Map<String, Object>> bookings(long userId) {
		return jdbcTemplate.queryForList("""
				SELECT b.id, b.booking_code, b.showtime_id, m.title AS movie_title,
					c.name AS cinema_name, a.name AS auditorium_name,
					b.status, b.total_amount_vnd, b.expires_at, b.created_at
				FROM bookings b
				JOIN showtimes st ON st.id = b.showtime_id
				JOIN movies m ON m.id = st.movie_id
				JOIN auditoriums a ON a.id = st.auditorium_id
				JOIN cinemas c ON c.id = a.cinema_id
				WHERE b.user_id = ? ORDER BY b.created_at DESC
				""", userId);
	}

	public List<Map<String, Object>> tickets(long userId) {
		return jdbcTemplate.queryForList("""
				SELECT t.id AS ticket_id, t.ticket_code, t.status AS ticket_status,
					m.title AS movie_title, st.starts_at, c.name AS cinema_name,
					a.name AS auditorium_name, s.seat_code
				FROM tickets t
				JOIN booking_seats bs ON bs.id = t.booking_seat_id
				JOIN showtime_seats ss ON ss.id = bs.showtime_seat_id
				JOIN showtimes st ON st.id = ss.showtime_id
				JOIN movies m ON m.id = st.movie_id
				JOIN auditoriums a ON a.id = st.auditorium_id
				JOIN cinemas c ON c.id = a.cinema_id
				JOIN seats s ON s.id = ss.seat_id
				WHERE t.current_owner_id = ?
				ORDER BY st.starts_at DESC, t.id DESC
				""", userId);
	}

	@Transactional
	public void cancelBooking(long userId, long bookingId) {
		Map<String, Object> booking = BookingSupport.one(jdbcTemplate, """
				SELECT id, status FROM bookings WHERE id = ? AND user_id = ? FOR UPDATE
				""", bookingId, userId, "Không tìm thấy đơn đặt vé");
		if (!"PENDING".equals(booking.get("status"))) {
			throw new ApiException(HttpStatus.CONFLICT, "Chỉ có thể hủy đơn đang chờ thanh toán");
		}
		jdbcTemplate.update("""
				UPDATE bookings SET status = 'CANCELLED', expires_at = NULL WHERE id = ?
				""", bookingId);
		jdbcTemplate.update("""
				UPDATE showtime_seats
				SET status = 'AVAILABLE', active_booking_id = NULL, hold_expires_at = NULL
				WHERE active_booking_id = ? AND status = 'HELD'
				""", bookingId);
		jdbcTemplate.update("""
				UPDATE payment_transactions
				SET status = 'CANCELLED'
				WHERE booking_id = ? AND status = 'PENDING'
				""", bookingId);
	}

	public Map<String, Object> booking(long userId, long bookingId) {
		Map<String, Object> result = BookingSupport.one(jdbcTemplate, """
				SELECT b.id, b.booking_code, b.user_id, b.showtime_id, b.status, b.total_amount_vnd,
					b.expires_at, b.created_at, m.title AS movie_title, st.starts_at, st.ends_at,
					c.name AS cinema_name, c.address AS cinema_address, a.name AS auditorium_name
				FROM bookings b
				JOIN showtimes st ON st.id = b.showtime_id
				JOIN movies m ON m.id = st.movie_id
				JOIN auditoriums a ON a.id = st.auditorium_id
				JOIN cinemas c ON c.id = a.cinema_id
				WHERE b.id = ? AND b.user_id = ?
				""", bookingId, userId, "Không tìm thấy đơn đặt vé");
		result.put("seats", jdbcTemplate.queryForList("""
				SELECT s.id AS seat_id, s.seat_code, st.type_code AS seat_type,
					bs.price_vnd, t.id AS ticket_id, t.ticket_code, t.status AS ticket_status
				FROM booking_seats bs
				JOIN showtime_seats ss ON ss.id = bs.showtime_seat_id
				JOIN seats s ON s.id = ss.seat_id
				JOIN seat_types st ON st.id = s.seat_type_id
				LEFT JOIN tickets t ON t.booking_seat_id = bs.id
				WHERE bs.booking_id = ? ORDER BY s.seat_row, s.seat_number
				""", bookingId));
		return result;
	}
}
