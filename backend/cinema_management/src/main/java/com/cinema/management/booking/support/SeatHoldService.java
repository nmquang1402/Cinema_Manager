package com.cinema.management.booking.support;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.cinema.management.common.ApiException;

@Service
public class SeatHoldService {

	private final JdbcTemplate jdbcTemplate;

	public SeatHoldService(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	public void ensureUniqueSeatIds(List<Long> seatIds) {
		if (new HashSet<>(seatIds).size() != seatIds.size()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Danh sách ghế có phần tử trùng lặp");
		}
	}

	public Map<String, Object> lockShowtime(long showtimeId) {
		return BookingSupport.one(jdbcTemplate, """
				SELECT st.id, st.auditorium_id, st.status, st.starts_at,
					st.regular_price_vnd, st.vip_price_vnd,
					a.status AS auditorium_status, c.status AS cinema_status,
					c.id AS cinema_id
				FROM showtimes st
				JOIN auditoriums a ON a.id = st.auditorium_id
				JOIN cinemas c ON c.id = a.cinema_id
				WHERE st.id = ? FOR UPDATE
				""", showtimeId, "Không tìm thấy suất chiếu");
	}

	public List<Map<String, Object>> lockSeatsForShowtime(long showtimeId, List<Long> seatIds) {
		String placeholders = String.join(",", java.util.Collections.nCopies(seatIds.size(), "?"));
		List<Object> parameters = new ArrayList<>();
		parameters.add(showtimeId);
		parameters.addAll(seatIds);
		List<Map<String, Object>> seats = jdbcTemplate.queryForList("""
				SELECT ss.id AS showtime_seat_id, ss.seat_id, ss.status, ss.active_booking_id,
					ss.hold_expires_at, st.type_code
				FROM showtime_seats ss
				JOIN seats s ON s.id = ss.seat_id
				JOIN seat_types st ON st.id = s.seat_type_id
				WHERE ss.showtime_id = ? AND ss.seat_id IN (%s)
				FOR UPDATE
				""".formatted(placeholders), parameters.toArray());
		if (seats.size() != seatIds.size()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Một hoặc nhiều ghế không thuộc suất chiếu này");
		}

		LocalDateTime currentTime = BookingSupport.now();
		for (Map<String, Object> seat : seats) {
			String status = (String) seat.get("status");
			LocalDateTime expiry = seat.get("hold_expires_at") == null
					? null
					: BookingSupport.localTime(seat.get("hold_expires_at"));
			if ("HELD".equals(status) && expiry != null && !expiry.isAfter(currentTime)) {
				Object oldBookingId = seat.get("active_booking_id");
				if (oldBookingId != null) {
					jdbcTemplate.update("""
							UPDATE bookings SET status = 'EXPIRED', expires_at = NULL
							WHERE id = ? AND status = 'PENDING'
							""", oldBookingId);
					jdbcTemplate.update("""
							UPDATE payment_transactions SET status = 'CANCELLED'
							WHERE booking_id = ? AND status = 'PENDING'
							""", oldBookingId);
				}
				jdbcTemplate.update("""
						UPDATE showtime_seats
						SET status = 'AVAILABLE', active_booking_id = NULL, hold_expires_at = NULL
						WHERE id = ?
						""", seat.get("showtime_seat_id"));
				status = "AVAILABLE";
			}
			if (!"AVAILABLE".equals(status)) {
				throw new ApiException(HttpStatus.CONFLICT, "Một hoặc nhiều ghế vừa được người khác giữ hoặc đặt");
			}
		}
		return seats;
	}

	public SeatPricing priceSeats(List<Map<String, Object>> seats, Map<String, Object> showtime) {
		long total = 0;
		Map<Long, Long> seatPrices = new LinkedHashMap<>();
		for (Map<String, Object> seat : seats) {
			long price = "VIP".equals(seat.get("type_code"))
					? ((Number) showtime.get("vip_price_vnd")).longValue()
					: ((Number) showtime.get("regular_price_vnd")).longValue();
			total = Math.addExact(total, price);
			seatPrices.put(((Number) seat.get("showtime_seat_id")).longValue(), price);
		}
		return new SeatPricing(total, seatPrices);
	}

	public void holdSeats(
			long bookingId,
			long showtimeId,
			List<Map<String, Object>> seats,
			Map<Long, Long> seatPrices,
			LocalDateTime expiresAt) {
		for (Map<String, Object> seat : seats) {
			long showtimeSeatId = ((Number) seat.get("showtime_seat_id")).longValue();
			int held = jdbcTemplate.update("""
					UPDATE showtime_seats
					SET status = 'HELD', active_booking_id = ?, hold_expires_at = ?
					WHERE id = ? AND status = 'AVAILABLE'
					""", bookingId, expiresAt, showtimeSeatId);
			if (held != 1) {
				throw new ApiException(HttpStatus.CONFLICT, "Ghế đã được giữ bởi một yêu cầu khác");
			}
			jdbcTemplate.update("""
					INSERT INTO booking_seats (booking_id, showtime_id, showtime_seat_id, price_vnd)
					VALUES (?, ?, ?, ?)
					""", bookingId, showtimeId, showtimeSeatId, seatPrices.get(showtimeSeatId));
		}
	}

	public record SeatPricing(long totalAmount, Map<Long, Long> seatPrices) {
	}
}
