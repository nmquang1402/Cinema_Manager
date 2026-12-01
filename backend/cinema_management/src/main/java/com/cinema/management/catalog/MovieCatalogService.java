package com.cinema.management.catalog;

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
import org.springframework.util.StringUtils;

import com.cinema.management.common.ApiException;
import com.cinema.management.common.CinemaDtos.MovieRequest;

@Service
public class MovieCatalogService {

	private static final Set<String> MOVIE_STATUSES = Set.of("COMING_SOON", "NOW_SHOWING", "STOPPED", "ENDED");
	private final JdbcTemplate jdbcTemplate;

	public MovieCatalogService(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	public List<Map<String, Object>> browse(String query, String status) {
		String search = query == null ? "" : query.trim();
		if (status != null && !MOVIE_STATUSES.contains(status)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Trạng thái phim không hợp lệ");
		}
		String statusFilter = status == null ? " AND m.status IN ('COMING_SOON', 'NOW_SHOWING')" : " AND m.status = ?";
		String sql = movieSelect() + """
				 WHERE (? = '' OR m.title LIKE CONCAT('%', ?, '%'))
				""" + statusFilter + " GROUP BY m.id ORDER BY m.release_date DESC, m.title";
		if (status == null) {
			return jdbcTemplate.queryForList(sql, search, search);
		}
		return jdbcTemplate.queryForList(sql, search, search, status);
	}

	public List<Map<String, Object>> browseAll(String query) {
		String search = query == null ? "" : query.trim();
		return jdbcTemplate.queryForList(
				movieSelect() + " WHERE (? = '' OR m.title LIKE CONCAT('%', ?, '%')) GROUP BY m.id"
						+ " ORDER BY m.release_date DESC, m.title",
				search, search);
	}

	public Map<String, Object> getMovie(long movieId) {
		List<Map<String, Object>> rows = jdbcTemplate.queryForList(
				movieSelect() + " WHERE m.id = ? GROUP BY m.id", movieId);
		if (rows.isEmpty()) {
			throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy phim");
		}
		return rows.getFirst();
	}

	@Transactional
	public void recordView(long userId, long movieId) {
		getMovie(movieId);
		jdbcTemplate.update("INSERT INTO movie_views (user_id, movie_id) VALUES (?, ?)", userId, movieId);
	}

	@Transactional
	public Map<String, Object> create(MovieRequest request) {
		validateStatus(request.status());
		KeyHolder key = new GeneratedKeyHolder();
		jdbcTemplate.update(connection -> {
			var statement = connection.prepareStatement("""
					INSERT INTO movies
						(title, synopsis, duration_minutes, release_date, poster_url, trailer_url, status)
					VALUES (?, ?, ?, ?, ?, ?, ?)
					""", java.sql.Statement.RETURN_GENERATED_KEYS);
			statement.setString(1, request.title().trim());
			statement.setString(2, request.synopsis());
			statement.setInt(3, request.durationMinutes());
			statement.setObject(4, request.releaseDate());
			statement.setString(5, request.posterUrl());
			statement.setString(6, request.trailerUrl());
			statement.setString(7, request.status());
			return statement;
		}, key);
		long movieId = requireGeneratedId(key);
		saveRelations(movieId, request);
		return getMovie(movieId);
	}

	@Transactional
	public Map<String, Object> update(long movieId, MovieRequest request) {
		validateStatus(request.status());
		int updated = jdbcTemplate.update("""
				UPDATE movies
				SET title = ?, synopsis = ?, duration_minutes = ?, release_date = ?,
					poster_url = ?, trailer_url = ?, status = ?
				WHERE id = ?
				""",
				request.title().trim(), request.synopsis(), request.durationMinutes(), request.releaseDate(),
				request.posterUrl(), request.trailerUrl(), request.status(), movieId);
		if (updated != 1) {
			throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy phim");
		}
		jdbcTemplate.update("DELETE FROM movie_genres WHERE movie_id = ?", movieId);
		jdbcTemplate.update("DELETE FROM movie_credits WHERE movie_id = ?", movieId);
		saveRelations(movieId, request);
		return getMovie(movieId);
	}

	@Transactional
	public void delete(long movieId) {
		if (jdbcTemplate.queryForObject("SELECT COUNT(*) FROM movies WHERE id = ?", Integer.class, movieId) == 0) {
			throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy phim");
		}
		if (jdbcTemplate.queryForObject("SELECT COUNT(*) FROM showtimes WHERE movie_id = ?", Integer.class, movieId) > 0) {
			throw new ApiException(HttpStatus.CONFLICT, "Không thể xóa phim đã có lịch chiếu");
		}
		jdbcTemplate.update("DELETE FROM movie_genres WHERE movie_id = ?", movieId);
		jdbcTemplate.update("DELETE FROM movie_credits WHERE movie_id = ?", movieId);
		jdbcTemplate.update("DELETE FROM movies WHERE id = ?", movieId);
	}

	public List<Map<String, Object>> recommendations(long userId) {
		return jdbcTemplate.queryForList("""
				SELECT m.id, m.title, m.synopsis, m.duration_minutes, m.release_date,
					m.poster_url, m.trailer_url, m.status,
					COUNT(DISTINCT matching.genre_id) AS matching_genres,
					COUNT(DISTINCT popularity.id) AS booking_count
				FROM movies m
				LEFT JOIN movie_genres matching
					ON matching.movie_id = m.id
					AND matching.genre_id IN (
						SELECT viewed_genre.genre_id
						FROM movie_views v
						JOIN movie_genres viewed_genre ON viewed_genre.movie_id = v.movie_id
						WHERE v.user_id = ?
						UNION
						SELECT booked_genre.genre_id
						FROM tickets t
						JOIN booking_seats bs ON bs.id = t.booking_seat_id
						JOIN showtime_seats ss ON ss.id = bs.showtime_seat_id
						JOIN showtimes st ON st.id = ss.showtime_id
						JOIN movie_genres booked_genre ON booked_genre.movie_id = st.movie_id
						WHERE t.current_owner_id = ?
					)
				LEFT JOIN showtimes popular_showtime ON popular_showtime.movie_id = m.id
				LEFT JOIN bookings popularity
					ON popularity.showtime_id = popular_showtime.id AND popularity.status = 'BOOKED'
				WHERE m.status IN ('COMING_SOON', 'NOW_SHOWING')
					AND NOT EXISTS (
						SELECT 1 FROM movie_views seen
						WHERE seen.user_id = ? AND seen.movie_id = m.id
					)
					AND NOT EXISTS (
						SELECT 1
						FROM tickets seen_ticket
						JOIN booking_seats seen_bs ON seen_bs.id = seen_ticket.booking_seat_id
						JOIN showtime_seats seen_ss ON seen_ss.id = seen_bs.showtime_seat_id
						JOIN showtimes seen_st ON seen_st.id = seen_ss.showtime_id
						WHERE seen_ticket.current_owner_id = ? AND seen_st.movie_id = m.id
					)
				GROUP BY m.id
				ORDER BY matching_genres DESC, booking_count DESC, m.release_date DESC
				LIMIT 10
				""", userId, userId, userId, userId);
	}

	private void saveRelations(long movieId, MovieRequest request) {
		for (String name : cleanNames(request.genres())) {
			jdbcTemplate.update("INSERT IGNORE INTO genres (name) VALUES (?)", name);
			long genreId = jdbcTemplate.queryForObject("SELECT id FROM genres WHERE name = ?", Long.class, name);
			jdbcTemplate.update("INSERT INTO movie_genres (movie_id, genre_id) VALUES (?, ?)", movieId, genreId);
		}
		saveCredits(movieId, request.directors(), "DIRECTOR");
		saveCredits(movieId, request.actors(), "ACTOR");
	}

	private void saveCredits(long movieId, List<String> names, String type) {
		for (String name : cleanNames(names)) {
			jdbcTemplate.update("INSERT IGNORE INTO movie_people (full_name) VALUES (?)", name);
			long personId = jdbcTemplate.queryForObject(
					"SELECT id FROM movie_people WHERE full_name = ?", Long.class, name);
			jdbcTemplate.update("""
					INSERT INTO movie_credits (movie_id, person_id, credit_type)
					VALUES (?, ?, ?)
					""", movieId, personId, type);
		}
	}

	private static List<String> cleanNames(List<String> names) {
		if (names == null) {
			return List.of();
		}
		List<String> cleaned = new ArrayList<>();
		for (String name : names) {
			if (StringUtils.hasText(name)) {
				String value = name.trim();
				if (value.length() > 150) {
					throw new ApiException(HttpStatus.BAD_REQUEST, "Tên thể loại hoặc diễn viên quá dài");
				}
				if (!cleaned.contains(value)) {
					cleaned.add(value);
				}
			}
		}
		return cleaned;
	}

	private static void validateStatus(String status) {
		if (!MOVIE_STATUSES.contains(status)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Trạng thái phim không hợp lệ");
		}
	}

	private static long requireGeneratedId(KeyHolder holder) {
		Number id = holder.getKey();
		if (id == null) {
			throw new IllegalStateException("Không thể tạo mã phim");
		}
		return id.longValue();
	}

	private static String movieSelect() {
		return """
				SELECT m.id, m.title, m.synopsis, m.duration_minutes, m.release_date,
					m.poster_url, m.trailer_url, m.status,
					GROUP_CONCAT(DISTINCT g.name ORDER BY g.name SEPARATOR ', ') AS genres,
					GROUP_CONCAT(DISTINCT CASE WHEN mc.credit_type = 'DIRECTOR' THEN p.full_name END
						ORDER BY p.full_name SEPARATOR ', ') AS directors,
					GROUP_CONCAT(DISTINCT CASE WHEN mc.credit_type = 'ACTOR' THEN p.full_name END
						ORDER BY p.full_name SEPARATOR ', ') AS actors
				FROM movies m
				LEFT JOIN movie_genres mg ON mg.movie_id = m.id
				LEFT JOIN genres g ON g.id = mg.genre_id
				LEFT JOIN movie_credits mc ON mc.movie_id = m.id
				LEFT JOIN movie_people p ON p.id = mc.person_id
				""";
	}
}
