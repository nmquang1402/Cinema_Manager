package com.cinema.management.booking.support;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.KeyHolder;

import com.cinema.management.common.ApiException;

public final class BookingSupport {

	private BookingSupport() {
	}

	public static Map<String, Object> one(JdbcTemplate jdbcTemplate, String sql, Object argument, String notFoundMessage) {
		List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, argument);
		if (rows.isEmpty()) {
			throw new ApiException(HttpStatus.NOT_FOUND, notFoundMessage);
		}
		return rows.getFirst();
	}

	public static Map<String, Object> one(
			JdbcTemplate jdbcTemplate, String sql, Object first, Object second, String notFoundMessage) {
		List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, first, second);
		if (rows.isEmpty()) {
			throw new ApiException(HttpStatus.NOT_FOUND, notFoundMessage);
		}
		return rows.getFirst();
	}

	public static long id(KeyHolder holder) {
		Number id = holder.getKey();
		if (id == null) {
			throw new IllegalStateException("Không thể tạo mã dữ liệu");
		}
		return id.longValue();
	}

	public static LocalDateTime localTime(Object value) {
		if (value instanceof java.sql.Timestamp timestamp) {
			return timestamp.toLocalDateTime();
		}
		if (value instanceof LocalDateTime dateTime) {
			return dateTime;
		}
		throw new IllegalStateException("Không thể đọc thời gian từ cơ sở dữ liệu");
	}

	public static LocalDateTime now() {
		return LocalDateTime.now(ZoneOffset.UTC);
	}

	public static ApiException forbidden(String message) {
		return new ApiException(HttpStatus.FORBIDDEN, message);
	}

	public static void ensurePendingBooking(Map<String, Object> booking) {
		if (!"PENDING".equals(booking.get("status"))
				|| booking.get("expires_at") == null
				|| !localTime(booking.get("expires_at")).isAfter(now())) {
			throw new ApiException(HttpStatus.CONFLICT, "Đơn đặt vé đã hết hạn hoặc không thể thanh toán");
		}
	}
}
