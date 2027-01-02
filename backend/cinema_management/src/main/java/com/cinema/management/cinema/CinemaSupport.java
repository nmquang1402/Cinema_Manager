package com.cinema.management.cinema;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.KeyHolder;

import com.cinema.management.common.ApiException;

public final class CinemaSupport {

	private CinemaSupport() {
	}

	public static Map<String, Object> queryOne(
			JdbcTemplate jdbcTemplate, String sql, Object argument, String notFoundMessage) {
		List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, argument);
		if (rows.isEmpty()) {
			throw notFound(notFoundMessage);
		}
		return rows.getFirst();
	}

	public static long requireId(KeyHolder holder) {
		Number id = holder.getKey();
		if (id == null) {
			throw new IllegalStateException("Không thể tạo mã dữ liệu");
		}
		return id.longValue();
	}

	public static ApiException notFound(String message) {
		return new ApiException(HttpStatus.NOT_FOUND, message);
	}
}
