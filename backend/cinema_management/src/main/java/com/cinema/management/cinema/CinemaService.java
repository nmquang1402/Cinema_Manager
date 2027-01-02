package com.cinema.management.cinema;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.cinema.management.common.ApiException;
import com.cinema.management.common.CinemaDtos.CinemaRequest;

@Service
public class CinemaService {

	private final JdbcTemplate jdbcTemplate;

	public CinemaService(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	public List<Map<String, Object>> cinemas() {
		return jdbcTemplate.queryForList("SELECT id, name, address, phone, status FROM cinemas ORDER BY name");
	}

	public List<Map<String, Object>> publicCinemas() {
		return jdbcTemplate.queryForList("""
				SELECT id, name, address, phone
				FROM cinemas WHERE status = 'ACTIVE' ORDER BY name
				""");
	}

	@Transactional
	public Map<String, Object> createCinema(CinemaRequest request) {
		validateCinemaStatus(request.status());
		ensureUniqueCinemaAddress(request.address(), null);
		KeyHolder key = new GeneratedKeyHolder();
		jdbcTemplate.update(connection -> {
			var statement = connection.prepareStatement(
					"INSERT INTO cinemas (name, address, phone, status) VALUES (?, ?, ?, ?)",
					java.sql.Statement.RETURN_GENERATED_KEYS);
			statement.setString(1, request.name().trim());
			statement.setString(2, request.address().trim());
			statement.setString(3, request.phone());
			statement.setString(4, request.status());
			return statement;
		}, key);
		return cinema(CinemaSupport.requireId(key));
	}

	@Transactional
	public Map<String, Object> updateCinema(long cinemaId, CinemaRequest request) {
		validateCinemaStatus(request.status());
		ensureUniqueCinemaAddress(request.address(), cinemaId);
		int updated = jdbcTemplate.update("""
				UPDATE cinemas SET name = ?, address = ?, phone = ?, status = ? WHERE id = ?
				""", request.name().trim(), request.address().trim(), request.phone(), request.status(), cinemaId);
		if (updated != 1) {
			throw CinemaSupport.notFound("Không tìm thấy rạp");
		}
		return cinema(cinemaId);
	}

	private Map<String, Object> cinema(long cinemaId) {
		return CinemaSupport.queryOne(jdbcTemplate,
				"SELECT id, name, address, phone, status FROM cinemas WHERE id = ?",
				cinemaId, "Không tìm thấy rạp");
	}

	private void ensureUniqueCinemaAddress(String address, Long excludeCinemaId) {
		String normalized = address.trim();
		int count = excludeCinemaId == null
				? jdbcTemplate.queryForObject("""
						SELECT COUNT(*) FROM cinemas WHERE LOWER(TRIM(address)) = LOWER(?)
						""", Integer.class, normalized)
				: jdbcTemplate.queryForObject("""
						SELECT COUNT(*) FROM cinemas WHERE LOWER(TRIM(address)) = LOWER(?) AND id <> ?
						""", Integer.class, normalized, excludeCinemaId);
		if (count > 0) {
			throw new ApiException(HttpStatus.CONFLICT, "Đã có rạp khác tại cùng địa điểm này");
		}
	}

	private static void validateCinemaStatus(String status) {
		if (!Set.of("ACTIVE", "INACTIVE").contains(status)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Trạng thái rạp không hợp lệ");
		}
	}
}
