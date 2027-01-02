package com.cinema.management.catalog;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.cinema.management.common.ApiException;

@Service
public class MovieCatalogService {

	private static final Set<String> MOVIE_STATUSES = Set.of("COMING_SOON", "NOW_SHOWING", "ENDED");
	private final JdbcTemplate jdbcTemplate;

	public MovieCatalogService(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	public List<Map<String, Object>> browse(String query, String status) {
		String search = query == null ? "" : query.trim();
		if (status != null && !MOVIE_STATUSES.contains(status)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Trạng thái phim không hợp lệ");
		}
		String statusExpression = movieStatusExpression();
		String statusFilter = status == null
				? " AND " + statusExpression + " IN ('COMING_SOON', 'NOW_SHOWING')"
				: " AND " + statusExpression + " = ?";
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

	public static String movieStatusExpression() {
		return """
				CASE
					WHEN m.showing_start_date IS NULL OR m.showing_end_date IS NULL THEN 'UNSCHEDULED'
					WHEN CURRENT_DATE < m.showing_start_date THEN 'COMING_SOON'
					WHEN CURRENT_DATE <= m.showing_end_date THEN 'NOW_SHOWING'
					ELSE 'ENDED'
				END
				""";
	}

	private static String movieSelect() {
		return """
				SELECT m.id, m.title, m.synopsis, m.duration_minutes, m.release_date,
					m.showing_start_date, m.showing_end_date,
					m.poster_url, m.trailer_url, %s AS status,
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
				""".formatted(movieStatusExpression());
	}
}
