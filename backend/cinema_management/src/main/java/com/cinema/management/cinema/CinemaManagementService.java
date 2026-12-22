package com.cinema.management.cinema;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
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

import com.cinema.management.common.ApiException;
import com.cinema.management.common.CinemaDtos.AuditoriumRequest;
import com.cinema.management.common.CinemaDtos.AuditoriumUpdateRequest;
import com.cinema.management.common.CinemaDtos.CinemaRequest;
import com.cinema.management.common.CinemaDtos.SeatTypeRequest;
import com.cinema.management.common.CinemaDtos.ShowtimeRequest;

@Service
public class CinemaManagementService {

	private static final ZoneId CINEMA_TIME_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
	private final JdbcTemplate jdbcTemplate;

	public CinemaManagementService(JdbcTemplate jdbcTemplate) {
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
		return cinema(requireId(key));
	}

	@Transactional
	public Map<String, Object> updateCinema(long cinemaId, CinemaRequest request) {
		validateCinemaStatus(request.status());
		ensureUniqueCinemaAddress(request.address(), cinemaId);
		int updated = jdbcTemplate.update("""
				UPDATE cinemas SET name = ?, address = ?, phone = ?, status = ? WHERE id = ?
				""", request.name().trim(), request.address().trim(), request.phone(), request.status(), cinemaId);
		if (updated != 1) {
			throw notFound("Không tìm thấy rạp");
		}
		return cinema(cinemaId);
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
			throw notFound("Không tìm thấy phòng chiếu");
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
			throw notFound("Không tìm thấy rạp đang hoạt động");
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
		long auditoriumId = requireId(key);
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
			throw notFound("Không tìm thấy phòng chiếu");
		}
		ensureUniqueAuditoriumName(cinemaIds.getFirst(), request.name(), auditoriumId);
		int updated = jdbcTemplate.update("""
				UPDATE auditoriums SET name = ?, status = ? WHERE id = ?
				""", request.name().trim(), request.status(), auditoriumId);
		if (updated != 1) {
			throw notFound("Không tìm thấy phòng chiếu");
		}
		return queryOne("""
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
			throw notFound("Không tìm thấy ghế");
		}
		return jdbcTemplate.queryForMap("""
				SELECT s.id, s.auditorium_id, s.seat_code, st.type_code, st.type_name, s.status
				FROM seats s JOIN seat_types st ON st.id = s.seat_type_id WHERE s.id = ?
				""", seatId);
	}

	public List<Map<String, Object>> showtimes(Long movieId, Long cinemaId, LocalDate date, boolean admin) {
		StringBuilder sql = new StringBuilder("""
				SELECT st.id, st.movie_id, m.title AS movie_title, st.auditorium_id, a.name AS auditorium_name,
					c.id AS cinema_id, c.name AS cinema_name, c.address AS cinema_address,
					st.starts_at, st.ends_at, st.regular_price_vnd, st.vip_price_vnd, st.status
				FROM showtimes st
				JOIN movies m ON m.id = st.movie_id
				JOIN auditoriums a ON a.id = st.auditorium_id
				JOIN cinemas c ON c.id = a.cinema_id
				WHERE 1 = 1
				""");
		List<Object> args = new ArrayList<>();
		if (movieId != null) {
			sql.append(" AND st.movie_id = ?");
			args.add(movieId);
		}
		if (cinemaId != null) {
			sql.append(" AND c.id = ?");
			args.add(cinemaId);
		}
		if (date != null) {
			LocalDateTime fromUtc = date.atStartOfDay(CINEMA_TIME_ZONE)
					.withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
			LocalDateTime toUtc = date.plusDays(1).atStartOfDay(CINEMA_TIME_ZONE)
					.withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
			sql.append(" AND st.starts_at >= ? AND st.starts_at < ?");
			args.add(fromUtc);
			args.add(toUtc);
		}
		if (!admin) {
			sql.append(" AND st.status = 'SCHEDULED' AND st.starts_at >= UTC_TIMESTAMP()")
					.append(" AND a.status = 'ACTIVE' AND c.status = 'ACTIVE'")
					.append("""
							AND CASE
								WHEN m.showing_start_date IS NULL OR m.showing_end_date IS NULL THEN 'UNSCHEDULED'
								WHEN CURRENT_DATE < m.showing_start_date THEN 'COMING_SOON'
								WHEN CURRENT_DATE <= m.showing_end_date THEN 'NOW_SHOWING'
								ELSE 'ENDED'
							END IN ('COMING_SOON', 'NOW_SHOWING')
							""");
		}
		sql.append(" ORDER BY st.starts_at");
		return jdbcTemplate.queryForList(sql.toString(), args.toArray());
	}

	public Map<String, Object> seats(long showtimeId) {
		Map<String, Object> showtime = queryOne("""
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

	@Transactional
	public Map<String, Object> createShowtime(ShowtimeRequest request) {
		Map<String, Object> movie = queryOne("""
				SELECT duration_minutes, release_date, showing_start_date, showing_end_date,
					CASE
						WHEN showing_start_date IS NULL OR showing_end_date IS NULL THEN 'UNSCHEDULED'
						WHEN CURRENT_DATE < showing_start_date THEN 'COMING_SOON'
						WHEN CURRENT_DATE <= showing_end_date THEN 'NOW_SHOWING'
						ELSE 'ENDED'
					END AS status
				FROM movies WHERE id = ?
				""", request.movieId(), "Không tìm thấy phim");
		if (!Set.of("NOW_SHOWING", "COMING_SOON").contains(movie.get("status"))) {
			throw new ApiException(HttpStatus.CONFLICT, "Phim chưa sẵn sàng để xếp lịch chiếu");
		}
		List<Long> activeRooms = jdbcTemplate.queryForList("""
				SELECT a.id FROM auditoriums a
				JOIN cinemas c ON c.id = a.cinema_id
				WHERE a.id = ? AND a.status = 'ACTIVE' AND c.status = 'ACTIVE'
				FOR UPDATE
				""", Long.class, request.auditoriumId());
		if (activeRooms.isEmpty()) {
			throw notFound("Không tìm thấy phòng chiếu đang hoạt động");
		}
		OffsetDateTime requestedStart = request.startsAt();
		LocalDateTime startsAt = requestedStart.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
		LocalDateTime endsAt = startsAt.plusMinutes(((Number) movie.get("duration_minutes")).longValue());
		if (!startsAt.isAfter(LocalDateTime.now(java.time.Clock.systemUTC()))) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Suất chiếu phải bắt đầu trong tương lai");
		}
		Object releaseDate = movie.get("release_date");
		if (releaseDate != null) {
			LocalDate releasedOn = releaseDate instanceof java.sql.Date date
					? date.toLocalDate()
					: (LocalDate) releaseDate;
			LocalDateTime releaseStart = releasedOn.atStartOfDay(CINEMA_TIME_ZONE)
					.withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
			if (startsAt.isBefore(releaseStart)) {
				throw new ApiException(HttpStatus.BAD_REQUEST,
						"Thời gian bắt đầu chiếu phải từ ngày phát hành phim trở đi");
			}
		}
		LocalDate showingStart = toLocalDate(movie.get("showing_start_date"));
		LocalDate showingEnd = toLocalDate(movie.get("showing_end_date"));
		LocalDate showDate = startsAt.atOffset(ZoneOffset.UTC)
				.atZoneSameInstant(CINEMA_TIME_ZONE).toLocalDate();
		if ((showingStart != null && showDate.isBefore(showingStart))
				|| (showingEnd != null && showDate.isAfter(showingEnd))) {
			throw new ApiException(HttpStatus.BAD_REQUEST,
					"Suất chiếu phải nằm trong khoảng thời gian chiếu của phim");
		}
		if (jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM showtimes
				WHERE auditorium_id = ? AND status = 'SCHEDULED'
					AND starts_at < ? AND ends_at > ?
				""", Integer.class, request.auditoriumId(), endsAt, startsAt) > 0) {
			throw new ApiException(HttpStatus.CONFLICT, "Thời gian bị trùng với suất chiếu khác");
		}
		Long seatCount = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM seats WHERE auditorium_id = ? AND status = 'ACTIVE'",
				Long.class, request.auditoriumId());
		if (seatCount == null || seatCount == 0) {
			throw new ApiException(HttpStatus.CONFLICT, "Phòng chiếu chưa có sơ đồ ghế");
		}
		KeyHolder key = new GeneratedKeyHolder();
		jdbcTemplate.update(connection -> {
			var statement = connection.prepareStatement("""
					INSERT INTO showtimes
						(movie_id, auditorium_id, starts_at, ends_at, regular_price_vnd, vip_price_vnd)
					VALUES (?, ?, ?, ?, ?, ?)
					""", java.sql.Statement.RETURN_GENERATED_KEYS);
			statement.setLong(1, request.movieId());
			statement.setLong(2, request.auditoriumId());
			statement.setObject(3, startsAt);
			statement.setObject(4, endsAt);
			statement.setLong(5, request.regularPriceVnd());
			statement.setLong(6, request.vipPriceVnd());
			return statement;
		}, key);
		long showtimeId = requireId(key);
		jdbcTemplate.update("""
				INSERT INTO showtime_seats (showtime_id, auditorium_id, seat_id)
				SELECT ?, auditorium_id, id FROM seats
				WHERE auditorium_id = ? AND status = 'ACTIVE'
				""", showtimeId, request.auditoriumId());
		return jdbcTemplate.queryForMap("""
				SELECT id, movie_id, auditorium_id, starts_at, ends_at, regular_price_vnd, vip_price_vnd, status
				FROM showtimes WHERE id = ?
				""", showtimeId);
	}

	@Transactional
	public void cancelShowtime(long showtimeId) {
		Map<String, Object> showtime = queryOne(
				"SELECT id, starts_at, status FROM showtimes WHERE id = ? FOR UPDATE",
				showtimeId, "Không tìm thấy suất chiếu");
		if (!"SCHEDULED".equals(showtime.get("status"))) {
			throw new ApiException(HttpStatus.CONFLICT, "Suất chiếu không ở trạng thái có thể hủy");
		}
		if (jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM bookings
				WHERE showtime_id = ? AND status = 'BOOKED'
				""", Integer.class, showtimeId) > 0) {
			throw new ApiException(HttpStatus.CONFLICT, "Không thể hủy suất chiếu đã bán vé");
		}
		LocalDateTime startsAt = localDateTime(showtime.get("starts_at"));
		if (!startsAt.isAfter(LocalDateTime.now(java.time.Clock.systemUTC()))) {
			throw new ApiException(HttpStatus.CONFLICT, "Không thể hủy suất chiếu đã bắt đầu");
		}
		jdbcTemplate.update("UPDATE showtimes SET status = 'CANCELLED' WHERE id = ?", showtimeId);
		jdbcTemplate.update("""
				UPDATE bookings SET status = 'CANCELLED', expires_at = NULL
				WHERE showtime_id = ? AND status = 'PENDING'
				""", showtimeId);
		jdbcTemplate.update("""
				UPDATE payment_transactions
				SET status = 'CANCELLED'
				WHERE status = 'PENDING'
					AND booking_id IN (SELECT id FROM bookings WHERE showtime_id = ?)
				""", showtimeId);
		jdbcTemplate.update("""
				UPDATE showtime_seats
				SET status = 'AVAILABLE', active_booking_id = NULL, hold_expires_at = NULL
				WHERE showtime_id = ? AND status = 'HELD'
				""", showtimeId);
	}

	private Map<String, Object> cinema(long cinemaId) {
		return queryOne("SELECT id, name, address, phone, status FROM cinemas WHERE id = ?",
				cinemaId, "Không tìm thấy rạp");
	}

	private long seatTypeId(String code) {
		Long id = jdbcTemplate.queryForObject("SELECT id FROM seat_types WHERE type_code = ?", Long.class, code);
		return id;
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

	private static void validateCinemaStatus(String status) {
		if (!Set.of("ACTIVE", "INACTIVE").contains(status)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Trạng thái rạp không hợp lệ");
		}
	}

	private Map<String, Object> queryOne(String sql, Object argument, String notFoundMessage) {
		List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, argument);
		if (rows.isEmpty()) {
			throw notFound(notFoundMessage);
		}
		return rows.getFirst();
	}

	private static long requireId(KeyHolder holder) {
		Number id = holder.getKey();
		if (id == null) {
			throw new IllegalStateException("Không thể tạo mã dữ liệu");
		}
		return id.longValue();
	}

	private static LocalDateTime localDateTime(Object value) {
		if (value instanceof java.sql.Timestamp timestamp) {
			return timestamp.toLocalDateTime();
		}
		if (value instanceof LocalDateTime dateTime) {
			return dateTime;
		}
		throw new IllegalStateException("Không thể đọc thời gian suất chiếu từ cơ sở dữ liệu");
	}

	private static LocalDate toLocalDate(Object value) {
		if (value == null) {
			return null;
		}
		if (value instanceof java.sql.Date date) {
			return date.toLocalDate();
		}
		if (value instanceof LocalDate date) {
			return date;
		}
		return LocalDate.parse(value.toString().substring(0, 10));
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

	private static ApiException notFound(String message) {
		return new ApiException(HttpStatus.NOT_FOUND, message);
	}
}
