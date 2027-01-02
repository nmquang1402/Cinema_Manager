package com.cinema.management.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import com.cinema.management.common.ApiException;
import com.cinema.management.common.CinemaDtos.MovieRequest;

class MovieShowingPeriodTest {

	private JdbcTemplate jdbcTemplate;
	private com.cinema.management.catalog.manage.MovieManagementService service;

	@BeforeEach
	void setUp() {
		DriverManagerDataSource dataSource = new DriverManagerDataSource(
				"jdbc:h2:mem:movie_showing_period_test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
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
		jdbcTemplate.execute("CREATE TABLE genres (id BIGINT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(150))");
		jdbcTemplate.execute("CREATE TABLE movie_genres (movie_id BIGINT, genre_id BIGINT)");
		jdbcTemplate.execute("CREATE TABLE movie_people (id BIGINT AUTO_INCREMENT PRIMARY KEY, full_name VARCHAR(150))");
		jdbcTemplate.execute("CREATE TABLE movie_credits (movie_id BIGINT, person_id BIGINT, credit_type VARCHAR(32))");
		service = new com.cinema.management.catalog.manage.MovieManagementService(jdbcTemplate, new MovieCatalogService(jdbcTemplate));
	}

	@Test
	void rejectsMovieShowingStartBeforeReleaseDate() {
		MovieRequest request = new MovieRequest(
				"Phim Thử", "Mô tả", 100, LocalDate.of(2027, 2, 1),
				LocalDate.of(2027, 1, 15), LocalDate.of(2027, 3, 1),
				null, null, List.of(), List.of(), List.of());

		ApiException exception = assertThrows(ApiException.class, () -> service.create(request));

		assertEquals(400, exception.getStatus().value());
	}

	@Test
	void allowsMovieShowingStartOnReleaseDate() {
		MovieRequest request = new MovieRequest(
				"Phim Thử", "Mô tả", 100, LocalDate.of(2027, 2, 1),
				LocalDate.of(2027, 2, 1), LocalDate.of(2027, 3, 1),
				null, null, List.of(), List.of(), List.of());

		Map<String, Object> movie = service.create(request);

		assertEquals("COMING_SOON", movie.get("status"));
	}
}
