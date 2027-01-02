package com.cinema.management.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import com.cinema.management.common.ApiException;
import com.cinema.management.common.CinemaDtos.MovieRequest;

class MovieDuplicateTest {

	private JdbcTemplate jdbcTemplate;
	private com.cinema.management.catalog.manage.MovieManagementService service;

	@BeforeEach
	void setUp() {
		DriverManagerDataSource dataSource = new DriverManagerDataSource(
				"jdbc:h2:mem:movie_duplicate_test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
				"sa", "");
		jdbcTemplate = new JdbcTemplate(dataSource);
		jdbcTemplate.execute("DROP ALL OBJECTS");
		jdbcTemplate.execute("""
				CREATE TABLE movies (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, title VARCHAR(255), synopsis TEXT,
					duration_minutes SMALLINT, release_date DATE,
					showing_start_date DATE, showing_end_date DATE,
					poster_url VARCHAR(2048), trailer_url VARCHAR(2048)
				)
				""");
		jdbcTemplate.execute("CREATE TABLE genres (id BIGINT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(150) UNIQUE)");
		jdbcTemplate.execute("CREATE TABLE movie_genres (movie_id BIGINT, genre_id BIGINT)");
		jdbcTemplate.execute("CREATE TABLE movie_people (id BIGINT AUTO_INCREMENT PRIMARY KEY, full_name VARCHAR(150) UNIQUE)");
		jdbcTemplate.execute("CREATE TABLE movie_credits (movie_id BIGINT, person_id BIGINT, credit_type VARCHAR(32))");
		service = new com.cinema.management.catalog.manage.MovieManagementService(jdbcTemplate, new MovieCatalogService(jdbcTemplate));
	}

	@Test
	void rejectsMovieWithSameTitleReleaseDateAndDirector() {
		LocalDate releaseDate = LocalDate.of(2027, 2, 1);
		service.create(movie("Phim Trùng", releaseDate, List.of("Nguyễn Văn A")));

		ApiException exception = assertThrows(ApiException.class, () -> service.create(
				movie("  phim trùng ", releaseDate, List.of("nguyễn văn a"))));

		assertEquals(409, exception.getStatus().value());
		assertTrue(exception.getMessage().contains("đạo diễn"));
		assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM movies", Integer.class));
	}

	@Test
	void allowsSameMovieDataWhenTitleOrReleaseDateOrDirectorDiffers() {
		LocalDate releaseDate = LocalDate.of(2027, 2, 1);
		service.create(movie("Phim Trùng", releaseDate, List.of("Nguyễn Văn A")));

		service.create(movie("Phim Khác", releaseDate, List.of("Nguyễn Văn A")));
		service.create(movie("Phim Trùng", releaseDate.plusDays(1), List.of("Nguyễn Văn A")));
		service.create(movie("Phim Trùng", releaseDate, List.of("Trần Thị B")));
		service.create(movie("Phim Trùng", releaseDate, List.of("Nguyễn Văn A", "Trần Thị B")));

		assertEquals(5, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM movies", Integer.class));
	}

	@Test
	void rejectsUpdatingMovieIntoDuplicateAndAllowsUpdatingItself() {
		LocalDate releaseDate = LocalDate.of(2027, 2, 1);
		long firstId = ((Number) service.create(
				movie("Phim Trùng", releaseDate, List.of("Nguyễn Văn A"))).get("id")).longValue();
		long secondId = ((Number) service.create(
				movie("Phim Khác", releaseDate, List.of("Nguyễn Văn A"))).get("id")).longValue();

		service.update(firstId, movie("Phim Trùng", releaseDate, List.of("Nguyễn Văn A")));

		ApiException exception = assertThrows(ApiException.class,
				() -> service.update(secondId, movie("Phim Trùng", releaseDate, List.of("Nguyễn Văn A"))));
		assertEquals(409, exception.getStatus().value());
	}

	private static MovieRequest movie(String title, LocalDate releaseDate, List<String> directors) {
		return new MovieRequest(
				title, "Mô tả", 100, releaseDate,
				releaseDate, releaseDate.plusDays(20),
				null, null, List.of(), directors, List.of());
	}
}
