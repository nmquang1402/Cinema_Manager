package com.cinema.management.cinema.auditorium;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.cinema.management.cinema.CinemaSupport;
import com.cinema.management.common.ApiException;
import com.cinema.management.common.CinemaDtos.AuditoriumRequest;
import com.cinema.management.common.CinemaDtos.AuditoriumUpdateRequest;
import com.cinema.management.common.CinemaDtos.SeatTypeRequest;

@Service
public class AuditoriumService {

	private final JdbcTemplate jdbcTemplate;

	public AuditoriumService(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	public List<Map<String, Object>> auditoriums(Long cinemaId) {
		if (cinemaId == null) {
			return jdbcTemplate.queryForList("""
					SELECT a.id, a.cinema_id, MAX(c.name) AS cinema_name, MAX(c.status) AS cinema_status,
						a.name, a.seat_rows, a.seat_columns, a.status,
						COUNT(s.id) AS seat_count
					FROM auditoriums a JOIN cinemas c ON c.id = a.cinema_id
					LEFT JOIN seats s ON s.auditorium_id = a.id
					GROUP BY a.id ORDER BY c.name, a.name
					""");
		}
		return jdbcTemplate.queryForList("""
				SELECT a.id, a.cinema_id, MAX(c.name) AS cinema_name, MAX(c.status) AS cinema_status,
					a.name, a.seat_rows, a.seat_columns, a.status,
					COUNT(s.id) AS seat_count
				FROM auditoriums a JOIN cinemas c ON c.id = a.cinema_id
				LEFT JOIN seats s ON s.auditorium_id = a.id
				WHERE a.cinema_id = ?
				GROUP BY a.id ORDER BY a.name
				""", cinemaId);
	}

	public List<Map<String, Object>> auditoriumSeats(long auditoriumId) {
		if (jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM auditoriums WHERE id = ?", Integer.class, auditoriumId) == 0) {
			throw CinemaSupport.notFound("Không tìm thấy phòng chiếu");
		}
		return jdbcTemplate.queryForList("""
				SELECT s.id, s.seat_row, s.seat_number, s.seat_code,
					st.type_code AS seat_type, st.type_name AS seat_type_name, s.status
				FROM seats s JOIN seat_types st ON st.id = s.seat_type_id
				WHERE s.auditorium_id = ?
				ORDER BY s.seat_row, s.seat_number
				""", auditoriumId);
	}

	@Transactional
	public Map<String, Object> createAuditorium(AuditoriumRequest request) {
		if (request.rows() * (long) request.columns() > 10_000) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Sơ đồ phòng không được vượt quá 10.000 ghế");
		}
		if (jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM cinemas WHERE id = ? AND status = 'ACTIVE'",
				Integer.class, request.cinemaId()) == 0) {
			throw CinemaSupport.notFound("Không tìm thấy rạp đang hoạt động");
		}
		ensureUniqueAuditoriumName(request.cinemaId(), request.name(), null);

		List<String> seatCodes = new ArrayList<>();
		Set<String> vipCodes = new HashSet<>();
		if (request.vipSeats() != null) {
			request.vipSeats().forEach(code -> vipCodes.add(code.trim().toUpperCase(java.util.Locale.ROOT)));
		}
		for (int row = 1; row <= request.rows(); row++) {
			String rowName = rowLabel(row);
			for (int number = 1; number <= request.columns(); number++) {
				String code = rowName + number;
				seatCodes.add(code);
			}
		}
		if (!new HashSet<>(seatCodes).containsAll(vipCodes)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Có ghế VIP không tồn tại trong sơ đồ");
		}

		long regularTypeId = seatTypeId("REGULAR");
		long vipTypeId = seatTypeId("VIP");
		KeyHolder key = new GeneratedKeyHolder();
		jdbcTemplate.update(connection -> {
			var statement = connection.prepareStatement("""
					INSERT INTO auditoriums (cinema_id, name, seat_rows, seat_columns)
					VALUES (?, ?, ?, ?)
					""", java.sql.Statement.RETURN_GENERATED_KEYS);
			statement.setLong(1, request.cinemaId());
			statement.setString(2, request.name().trim());
			statement.setInt(3, request.rows());
			statement.setInt(4, request.columns());
			return statement;
		}, key);
		long auditoriumId = CinemaSupport.requireId(key);
		for (String seatCode : seatCodes) {
			String row = seatCode.replaceAll("\\d+$", "");
			int number = Integer.parseInt(seatCode.substring(row.length()));
			jdbcTemplate.update("""
					INSERT INTO seats (auditorium_id, seat_type_id, seat_row, seat_number, seat_code)
					VALUES (?, ?, ?, ?, ?)
					""",
					auditoriumId, vipCodes.contains(seatCode) ? vipTypeId : regularTypeId,
					row, number, seatCode);
		}
		return jdbcTemplate.queryForMap("""
				SELECT a.id, a.cinema_id, a.name, a.seat_rows, a.seat_columns, a.status,
					COUNT(s.id) AS seat_count
				FROM auditoriums a LEFT JOIN seats s ON s.auditorium_id = a.id
				WHERE a.id = ? GROUP BY a.id
				""", auditoriumId);
	}

	@Transactional
	public Map<String, Object> updateAuditorium(long auditoriumId, AuditoriumUpdateRequest request) {
		if (!Set.of("ACTIVE", "INACTIVE").contains(request.status())) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Trạng thái phòng chiếu không hợp lệ");
		}
		List<Long> cinemaIds = jdbcTemplate.queryForList(
				"SELECT cinema_id FROM auditoriums WHERE id = ?", Long.class, auditoriumId);
		if (cinemaIds.isEmpty()) {
			throw CinemaSupport.notFound("Không tìm thấy phòng chiếu");
		}
		ensureUniqueAuditoriumName(cinemaIds.getFirst(), request.name(), auditoriumId);
		int updated = jdbcTemplate.update("""
				UPDATE auditoriums SET name = ?, status = ? WHERE id = ?
				""", request.name().trim(), request.status(), auditoriumId);
		if (updated != 1) {
			throw CinemaSupport.notFound("Không tìm thấy phòng chiếu");
		}
		return CinemaSupport.queryOne(jdbcTemplate, """
				SELECT a.id, a.cinema_id, c.name AS cinema_name, a.name, a.seat_rows, a.seat_columns, a.status
				FROM auditoriums a JOIN cinemas c ON c.id = a.cinema_id
				WHERE a.id = ?
				""", auditoriumId, "Không tìm thấy phòng chiếu");
	}

	@Transactional
	public Map<String, Object> updateSeatType(long seatId, SeatTypeRequest request) {
		String typeCode = request.typeCode().trim().toUpperCase(java.util.Locale.ROOT);
		if (!Set.of("REGULAR", "VIP").contains(typeCode)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Loại ghế chỉ được là REGULAR hoặc VIP");
		}
		if (jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM showtime_seats
				WHERE seat_id = ?
				""", Integer.class, seatId) > 0) {
			throw new ApiException(HttpStatus.CONFLICT, "Chỉ có thể đổi loại ghế trước khi xếp lịch chiếu");
		}
		int updated = jdbcTemplate.update("""
				UPDATE seats SET seat_type_id = (SELECT id FROM seat_types WHERE type_code = ?)
				WHERE id = ?
				""", typeCode, seatId);
		if (updated != 1) {
			throw CinemaSupport.notFound("Không tìm thấy ghế");
		}
		return jdbcTemplate.queryForMap("""
				SELECT s.id, s.auditorium_id, s.seat_code, st.type_code, st.type_name, s.status
				FROM seats s JOIN seat_types st ON st.id = s.seat_type_id WHERE s.id = ?
				""", seatId);
	}

	private long seatTypeId(String code) {
		Long id = jdbcTemplate.queryForObject("SELECT id FROM seat_types WHERE type_code = ?", Long.class, code);
		return id;
	}

	private void ensureUniqueAuditoriumName(long cinemaId, String name, Long excludeAuditoriumId) {
		String normalized = name.trim();
		int count = excludeAuditoriumId == null
				? jdbcTemplate.queryForObject("""
						SELECT COUNT(*) FROM auditoriums
						WHERE cinema_id = ? AND LOWER(TRIM(name)) = LOWER(?)
						""", Integer.class, cinemaId, normalized)
				: jdbcTemplate.queryForObject("""
						SELECT COUNT(*) FROM auditoriums
						WHERE cinema_id = ? AND LOWER(TRIM(name)) = LOWER(?) AND id <> ?
						""", Integer.class, cinemaId, normalized, excludeAuditoriumId);
		if (count > 0) {
			throw new ApiException(HttpStatus.CONFLICT, "Rạp này đã có phòng chiếu cùng mã phòng");
		}
	}

	private static String rowLabel(int row) {
		StringBuilder label = new StringBuilder();
		while (row > 0) {
			row--;
			label.insert(0, (char) ('A' + row % 26));
			row /= 26;
		}
		return label.toString();
	}
}
