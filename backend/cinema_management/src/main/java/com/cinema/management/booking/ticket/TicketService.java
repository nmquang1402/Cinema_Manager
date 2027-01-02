package com.cinema.management.booking.ticket;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.cinema.management.booking.support.BookingSupport;
import com.cinema.management.common.ApiException;

@Service
public class TicketService {

	private final JdbcTemplate jdbcTemplate;

	public TicketService(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	public List<Map<String, Object>> searchTickets(long staffUserId, String query) {
		String value = query == null ? "" : query.trim();
		if (value.isEmpty()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Vui lòng nhập mã vé, mã đặt chỗ hoặc số điện thoại");
		}
		List<Long> cinemaIds = jdbcTemplate.queryForList("""
				SELECT cinema_id FROM staff_shifts
				WHERE staff_user_id = ? AND status = 'IN_PROGRESS'
				""", Long.class, staffUserId);
		if (cinemaIds.isEmpty()) {
			throw new ApiException(HttpStatus.CONFLICT, "Bạn chưa bắt đầu ca làm");
		}
		String phone = normalizePhone(value);
		return jdbcTemplate.queryForList("""
				SELECT t.id AS ticket_id, t.ticket_code, t.status AS ticket_status, b.booking_code,
					COALESCE(u.full_name, b.buyer_name) AS owner_name,
					COALESCE(u.phone, b.buyer_phone) AS owner_phone, m.title AS movie_title,
					st.starts_at, c.name AS cinema_name, a.name AS auditorium_name, s.seat_code
				FROM tickets t
				JOIN booking_seats bs ON bs.id = t.booking_seat_id
				JOIN showtime_seats ss ON ss.id = bs.showtime_seat_id
				JOIN showtimes st ON st.id = ss.showtime_id
				JOIN movies m ON m.id = st.movie_id
				JOIN bookings b ON b.id = bs.booking_id
				JOIN auditoriums a ON a.id = st.auditorium_id
				JOIN cinemas c ON c.id = a.cinema_id
				JOIN seats s ON s.id = ss.seat_id
				LEFT JOIN users u ON u.id = t.current_owner_id
				WHERE c.id = ? AND (t.ticket_code = ? OR b.booking_code = ?
					OR COALESCE(u.phone, b.buyer_phone) = ?
					OR COALESCE(u.phone, b.buyer_phone) = ?)
				ORDER BY st.starts_at, s.seat_row, s.seat_number
				""", cinemaIds.getFirst(), value, value, value, phone);
	}

	private static String normalizePhone(String value) {
		String digits = value.replaceAll("\\D", "");
		if (digits.length() == 9) {
			return "0" + digits;
		}
		if (digits.startsWith("84") && digits.length() == 11) {
			return "0" + digits.substring(2);
		}
		return digits;
	}

	@Transactional
	public Map<String, Object> checkIn(long staffUserId, String ticketCode) {
		if (jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM staff_profiles WHERE user_id = ?", Integer.class, staffUserId) == 0) {
			throw BookingSupport.forbidden("Tài khoản chưa được thiết lập hồ sơ nhân viên");
		}
		List<Long> cinemaIds = jdbcTemplate.queryForList("""
				SELECT cinema_id FROM staff_shifts
				WHERE staff_user_id = ? AND status = 'IN_PROGRESS'
				""", Long.class, staffUserId);
		if (cinemaIds.isEmpty()) {
			throw new ApiException(HttpStatus.CONFLICT, "Bạn chưa bắt đầu ca làm");
		}
		Map<String, Object> ticket = BookingSupport.one(jdbcTemplate, """
				SELECT t.id, t.status, st.starts_at, st.ends_at, c.id AS cinema_id
				FROM tickets t
				JOIN booking_seats bs ON bs.id = t.booking_seat_id
				JOIN showtime_seats ss ON ss.id = bs.showtime_seat_id
				JOIN showtimes st ON st.id = ss.showtime_id
				JOIN auditoriums a ON a.id = st.auditorium_id
				JOIN cinemas c ON c.id = a.cinema_id
				WHERE t.ticket_code = ? FOR UPDATE
				""", ticketCode.trim(), "Không tìm thấy vé");
		if (((Number) ticket.get("cinema_id")).longValue() != cinemaIds.getFirst()) {
			throw new ApiException(HttpStatus.FORBIDDEN, "Vé không thuộc rạp đang mở ca");
		}
		if (!"BOOKED".equals(ticket.get("status"))) {
			throw new ApiException(HttpStatus.CONFLICT, "Vé đã được sử dụng hoặc không hợp lệ");
		}
		LocalDateTime startsAt = BookingSupport.localTime(ticket.get("starts_at"));
		LocalDateTime endsAt = BookingSupport.localTime(ticket.get("ends_at"));
		if (BookingSupport.now().isBefore(startsAt.minusMinutes(30))
				|| BookingSupport.now().isAfter(endsAt)) {
			throw new ApiException(HttpStatus.CONFLICT, "Vé chưa đến thời gian check-in hoặc suất chiếu đã kết thúc");
		}
		long ticketId = ((Number) ticket.get("id")).longValue();
		jdbcTemplate.update("UPDATE tickets SET status = 'CHECKED_IN' WHERE id = ?", ticketId);
		jdbcTemplate.update("""
				INSERT INTO ticket_checkins (ticket_id, staff_user_id, checked_in_at)
				VALUES (?, ?, UTC_TIMESTAMP())
				""", ticketId, staffUserId);
		return Map.of("ticketId", ticketId, "ticketCode", ticketCode.trim(),
				"status", "CHECKED_IN", "checkedInAt", BookingSupport.now());
	}
}
