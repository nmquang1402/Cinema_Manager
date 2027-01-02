package com.cinema.management.cinema.showtime;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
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
import com.cinema.management.common.CinemaDtos.ShowtimeRequest;

@Service
public class ShowtimeService {

	private static final ZoneId CINEMA_TIME_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
	private final JdbcTemplate jdbcTemplate;

	public ShowtimeService(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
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

	@Transactional
	public Map<String, Object> createShowtime(ShowtimeRequest request) {
		Map<String, Object> movie = CinemaSupport.queryOne(jdbcTemplate, """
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
			throw CinemaSupport.notFound("Không tìm thấy phòng chiếu đang hoạt động");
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
		long showtimeId = CinemaSupport.requireId(key);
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
		Map<String, Object> showtime = CinemaSupport.queryOne(jdbcTemplate,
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
}
