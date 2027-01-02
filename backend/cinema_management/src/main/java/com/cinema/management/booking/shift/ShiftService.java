package com.cinema.management.booking.shift;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.cinema.management.booking.support.BookingSupport;
import com.cinema.management.common.ApiException;

@Service
public class ShiftService {

	private final JdbcTemplate jdbcTemplate;

	public ShiftService(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	public Map<String, Object> activeShift(long staffUserId) {
		List<Map<String, Object>> shifts = jdbcTemplate.queryForList("""
				SELECT id, cinema_id FROM staff_shifts
				WHERE staff_user_id = ? AND status = 'IN_PROGRESS'
				FOR UPDATE
				""", staffUserId);
		if (shifts.isEmpty()) {
			throw new ApiException(HttpStatus.CONFLICT, "Bạn chưa bắt đầu ca làm");
		}
		if (shifts.size() > 1) {
			throw new ApiException(HttpStatus.CONFLICT, "Bạn có nhiều ca làm đang mở; vui lòng liên hệ quản trị viên");
		}
		return shifts.getFirst();
	}

	@Transactional
	public Map<String, Object> startShift(long staffUserId, long cinemaId) {
		Map<String, Object> profile = BookingSupport.one(jdbcTemplate, """
				SELECT staff_code, cinema_id
				FROM staff_profiles
				WHERE user_id = ?
				FOR UPDATE
				""", staffUserId, "Tài khoản chưa được thiết lập hồ sơ nhân viên");
		if (profile.get("cinema_id") != null
				&& ((Number) profile.get("cinema_id")).longValue() != cinemaId) {
			throw new ApiException(HttpStatus.FORBIDDEN,
					"Nhân viên không được bắt đầu ca tại rạp này");
		}
		if (jdbcTemplate.queryForList("""
				SELECT id FROM cinemas
				WHERE id = ? AND status = 'ACTIVE'
				FOR UPDATE
				""", cinemaId).isEmpty()) {
			throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy rạp đang hoạt động");
		}
		if (jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM staff_shifts
				WHERE staff_user_id = ? AND status = 'IN_PROGRESS'
				""", Integer.class, staffUserId) > 0) {
			throw new ApiException(HttpStatus.CONFLICT, "Nhân viên đang có ca làm chưa kết thúc");
		}
		KeyHolder key = new GeneratedKeyHolder();
		jdbcTemplate.update(connection -> {
			var statement = connection.prepareStatement("""
					INSERT INTO staff_shifts (staff_user_id, cinema_id, started_at, status)
					VALUES (?, ?, UTC_TIMESTAMP(), 'IN_PROGRESS')
					""", java.sql.Statement.RETURN_GENERATED_KEYS);
			statement.setLong(1, staffUserId);
			statement.setLong(2, cinemaId);
			return statement;
		}, key);
		return BookingSupport.one(jdbcTemplate,
				"SELECT id, staff_user_id, cinema_id, started_at, ended_at, status FROM staff_shifts WHERE id = ?",
				BookingSupport.id(key), "Không tìm thấy ca làm");
	}

	public Map<String, Object> currentShift(long staffUserId) {
		List<Map<String, Object>> shifts = jdbcTemplate.queryForList("""
				SELECT id, staff_user_id, cinema_id, started_at, ended_at, status
				FROM staff_shifts
				WHERE staff_user_id = ? AND status = 'IN_PROGRESS'
				ORDER BY id DESC
				""", staffUserId);
		return shifts.isEmpty() ? null : shifts.getFirst();
	}

	public List<Map<String, Object>> activeCinemas() {
		return jdbcTemplate.queryForList("""
				SELECT id, name FROM cinemas
				WHERE status = 'ACTIVE'
				ORDER BY name
				""");
	}

	@Transactional
	public Map<String, Object> endShift(long staffUserId) {
		List<Long> shiftIds = jdbcTemplate.queryForList("""
				SELECT id FROM staff_shifts
				WHERE staff_user_id = ? AND status = 'IN_PROGRESS'
				FOR UPDATE
				""", Long.class, staffUserId);
		if (shiftIds.isEmpty()) {
			throw new ApiException(HttpStatus.CONFLICT, "Nhân viên không có ca làm đang mở");
		}
		long shiftId = shiftIds.getFirst();
		jdbcTemplate.update("""
				UPDATE staff_shifts
				SET status = 'COMPLETED', ended_at = UTC_TIMESTAMP()
				WHERE id = ?
				""", shiftId);
		return BookingSupport.one(jdbcTemplate,
				"SELECT id, staff_user_id, cinema_id, started_at, ended_at, status FROM staff_shifts WHERE id = ?",
				shiftId, "Không tìm thấy ca làm");
	}
}
