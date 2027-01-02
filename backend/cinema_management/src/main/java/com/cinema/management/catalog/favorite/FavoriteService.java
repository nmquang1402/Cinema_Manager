package com.cinema.management.catalog.favorite;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.cinema.management.catalog.MovieCatalogService;
import com.cinema.management.common.ApiException;

@Service
public class FavoriteService {

	private final JdbcTemplate jdbcTemplate;

	public FavoriteService(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	public List<Map<String, Object>> favorites(long userId) {
		return jdbcTemplate.queryForList("""
				SELECT m.id, m.title, m.synopsis, m.duration_minutes, m.release_date,
					m.showing_start_date, m.showing_end_date, m.poster_url, m.trailer_url,
					%s AS status,
					GROUP_CONCAT(DISTINCT g.name ORDER BY g.name SEPARATOR ', ') AS genres,
					GROUP_CONCAT(DISTINCT CASE WHEN mc.credit_type = 'DIRECTOR' THEN p.full_name END
						ORDER BY p.full_name SEPARATOR ', ') AS directors,
					GROUP_CONCAT(DISTINCT CASE WHEN mc.credit_type = 'ACTOR' THEN p.full_name END
						ORDER BY p.full_name SEPARATOR ', ') AS actors
				FROM movie_favorites f
				JOIN movies m ON m.id = f.movie_id
				LEFT JOIN movie_genres mg ON mg.movie_id = m.id
				LEFT JOIN genres g ON g.id = mg.genre_id
				LEFT JOIN movie_credits mc ON mc.movie_id = m.id
				LEFT JOIN movie_people p ON p.id = mc.person_id
				WHERE f.user_id = ?
				GROUP BY m.id, f.created_at
				ORDER BY f.created_at DESC, m.title
				""".formatted(MovieCatalogService.movieStatusExpression()), userId);
	}

	@Transactional
	public void addFavorite(long userId, long movieId) {
		if (jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM movies WHERE id = ?", Integer.class, movieId) == 0) {
			throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy phim");
		}
		jdbcTemplate.update(
				"INSERT IGNORE INTO movie_favorites (user_id, movie_id) VALUES (?, ?)", userId, movieId);
	}

	@Transactional
	public void removeFavorite(long userId, long movieId) {
		jdbcTemplate.update(
				"DELETE FROM movie_favorites WHERE user_id = ? AND movie_id = ?", userId, movieId);
	}
}
