package com.cinema.management.catalog.manage;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.cinema.management.catalog.MovieCatalogService;
import com.cinema.management.common.ApiException;
import com.cinema.management.common.CinemaDtos.MovieRequest;

@Service
public class MovieManagementService {

	private final JdbcTemplate jdbcTemplate;
	private final MovieCatalogService movieCatalogService;

	public MovieManagementService(JdbcTemplate jdbcTemplate, MovieCatalogService movieCatalogService) {
		this.jdbcTemplate = jdbcTemplate;
		this.movieCatalogService = movieCatalogService;
	}

	@Transactional
	public Map<String, Object> create(MovieRequest request) {
		validateShowingPeriod(request);
		ensureUniqueMovie(request, null);
		KeyHolder key = new GeneratedKeyHolder();
		jdbcTemplate.update(connection -> {
			var statement = connection.prepareStatement("""
					INSERT INTO movies
						(title, synopsis, duration_minutes, release_date,
						 showing_start_date, showing_end_date, poster_url, trailer_url)
					VALUES (?, ?, ?, ?, ?, ?, ?, ?)
					""", java.sql.Statement.RETURN_GENERATED_KEYS);
			statement.setString(1, request.title().trim());
			statement.setString(2, request.synopsis());
			statement.setInt(3, request.durationMinutes());
			statement.setObject(4, request.releaseDate());
			statement.setObject(5, request.showingStartDate());
			statement.setObject(6, request.showingEndDate());
			statement.setString(7, request.posterUrl());
			statement.setString(8, request.trailerUrl());
			return statement;
		}, key);
		long movieId = requireGeneratedId(key);
		saveRelations(movieId, request);
		return movieCatalogService.getMovie(movieId);
	}

	@Transactional
	public Map<String, Object> update(long movieId, MovieRequest request) {
		validateShowingPeriod(request);
		ensureUniqueMovie(request, movieId);
		int updated = jdbcTemplate.update("""
				UPDATE movies
				SET title = ?, synopsis = ?, duration_minutes = ?, release_date = ?,
					showing_start_date = ?, showing_end_date = ?, poster_url = ?, trailer_url = ?
				WHERE id = ?
				""",
				request.title().trim(), request.synopsis(), request.durationMinutes(), request.releaseDate(),
				request.showingStartDate(), request.showingEndDate(), request.posterUrl(), request.trailerUrl(), movieId);
		if (updated != 1) {
			throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy phim");
		}
		jdbcTemplate.update("DELETE FROM movie_genres WHERE movie_id = ?", movieId);
		jdbcTemplate.update("DELETE FROM movie_credits WHERE movie_id = ?", movieId);
		saveRelations(movieId, request);
		return movieCatalogService.getMovie(movieId);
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

	private void ensureUniqueMovie(MovieRequest request, Long excludeMovieId) {
		StringBuilder sql = new StringBuilder(
				"SELECT id FROM movies WHERE LOWER(TRIM(title)) = LOWER(?)");
		List<Object> args = new ArrayList<>();
		args.add(request.title().trim());
		if (request.releaseDate() == null) {
			sql.append(" AND release_date IS NULL");
		} else {
			sql.append(" AND release_date = ?");
			args.add(request.releaseDate());
		}
		if (excludeMovieId != null) {
			sql.append(" AND id <> ?");
			args.add(excludeMovieId);
		}
		List<Long> candidates = jdbcTemplate.queryForList(sql.toString(), Long.class, args.toArray());
		if (candidates.isEmpty()) {
			return;
		}
		Set<String> directors = normalizeNames(request.directors());
		for (Long candidateId : candidates) {
			Set<String> candidateDirectors = new HashSet<>();
			for (String name : jdbcTemplate.queryForList("""
					SELECT p.full_name FROM movie_credits mc
					JOIN movie_people p ON p.id = mc.person_id
					WHERE mc.movie_id = ? AND mc.credit_type = 'DIRECTOR'
					""", String.class, candidateId)) {
				candidateDirectors.add(normalizeName(name));
			}
			if (candidateDirectors.equals(directors)) {
				throw new ApiException(HttpStatus.CONFLICT,
						"Đã có phim cùng tên, ngày phát hành và đạo diễn");
			}
		}
	}

	private static Set<String> normalizeNames(List<String> names) {
		Set<String> result = new HashSet<>();
		if (names == null) {
			return result;
		}
		for (String name : names) {
			if (StringUtils.hasText(name)) {
				result.add(normalizeName(name));
			}
		}
		return result;
	}

	private static String normalizeName(String name) {
		return name.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
	}

	private static void validateShowingPeriod(MovieRequest request) {
		if (request.showingStartDate() == null || request.showingEndDate() == null) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Vui lòng chọn đầy đủ khoảng thời gian chiếu");
		}
		if (request.releaseDate() != null && request.showingStartDate().isBefore(request.releaseDate())) {
			throw new ApiException(HttpStatus.BAD_REQUEST,
					"Ngày bắt đầu chiếu phải từ ngày phát hành phim trở đi");
		}
		if (request.showingEndDate().isBefore(request.showingStartDate())) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Ngày kết thúc chiếu phải bằng hoặc sau ngày bắt đầu chiếu");
		}
	}

	private static long requireGeneratedId(KeyHolder holder) {
		Number id = holder.getKey();
		if (id == null) {
			throw new IllegalStateException("Không thể tạo mã phim");
		}
		return id.longValue();
	}
}
