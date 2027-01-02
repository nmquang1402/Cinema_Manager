package com.cinema.management.cinema.showtime;

import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.cinema.management.cinema.CinemaSupport;

@Service
public class SeatMapService {

	private final JdbcTemplate jdbcTemplate;

	public SeatMapService(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	public Map<String, Object> seats(long showtimeId) {
		Map<String, Object> showtime = CinemaSupport.queryOne(jdbcTemplate, """
				SELECT a.seat_rows, a.seat_columns
				FROM showtimes st
				JOIN auditoriums a ON a.id = st.auditorium_id
				WHERE st.id = ?
				""", showtimeId, "Không tìm thấy suất chiếu");
		List<Map<String, Object>> seats = jdbcTemplate.queryForList("""
				SELECT ss.id AS showtime_seat_id, s.id AS seat_id, s.seat_row, s.seat_number,
					s.seat_code, st.type_code AS seat_type,
					CASE
						WHEN ss.status = 'HELD' AND ss.hold_expires_at <= UTC_TIMESTAMP() THEN 'AVAILABLE'
						ELSE ss.status
					END AS status,
					CASE WHEN st.type_code = 'VIP' THEN sh.vip_price_vnd ELSE sh.regular_price_vnd END AS price_vnd
				FROM showtime_seats ss
				JOIN seats s ON s.id = ss.seat_id
				JOIN seat_types st ON st.id = s.seat_type_id
				JOIN showtimes sh ON sh.id = ss.showtime_id
				WHERE ss.showtime_id = ? AND s.status = 'ACTIVE'
				ORDER BY s.seat_row, s.seat_number
				""", showtimeId);
		return Map.of(
				"seat_rows", showtime.get("seat_rows"),
				"seat_columns", showtime.get("seat_columns"),
				"seats", seats);
	}
}
