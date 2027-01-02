package com.cinema.management.cinema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;

import com.cinema.management.common.ApiException;
import com.cinema.management.common.CinemaDtos.ShowtimeRequest;

class ShowtimeReleaseDateTest {

	private JdbcTemplate jdbcTemplate;
	private com.cinema.management.cinema.showtime.ShowtimeService service;

	@BeforeEach
	void setUp() {
		DriverManagerDataSource dataSource = new DriverManagerDataSource(
				"jdbc:h2:mem:showtime_release_test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
				"sa", "");
		jdbcTemplate = new JdbcTemplate(dataSource);
		jdbcTemplate.execute("DROP ALL OBJECTS");
		jdbcTemplate.execute("CREATE TABLE cinemas (id BIGINT PRIMARY KEY, status VARCHAR(16))");
		jdbcTemplate.execute("CREATE TABLE auditoriums (id BIGINT PRIMARY KEY, cinema_id BIGINT, status VARCHAR(16))");
		jdbcTemplate.execute("""
				CREATE TABLE movies (
					id BIGINT PRIMARY KEY, duration_minutes INT,
					release_date DATE, showing_start_date DATE, showing_end_date DATE
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE showtimes (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, movie_id BIGINT, auditorium_id BIGINT,
					starts_at TIMESTAMP, ends_at TIMESTAMP, regular_price_vnd BIGINT,
					vip_price_vnd BIGINT, status VARCHAR(16) DEFAULT 'SCHEDULED'
				)
				""");
		jdbcTemplate.execute("CREATE TABLE seats (id BIGINT PRIMARY KEY, auditorium_id BIGINT, status VARCHAR(16))");
		jdbcTemplate.execute("""
				CREATE TABLE showtime_seats (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, showtime_id BIGINT,
					auditorium_id BIGINT, seat_id BIGINT
				)
				""");
		jdbcTemplate.update("INSERT INTO cinemas (id, status) VALUES (1, 'ACTIVE')");
		jdbcTemplate.update("INSERT INTO auditoriums (id, cinema_id, status) VALUES (1, 1, 'ACTIVE')");
		jdbcTemplate.update("INSERT INTO seats (id, auditorium_id, status) VALUES (1, 1, 'ACTIVE')");
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
		jdbcTemplate.update("""
				INSERT INTO movies (id, duration_minutes, release_date, showing_start_date, showing_end_date)
				VALUES (?, 90, ?, ?, ?)
				""", 1L, today.plusDays(2), today.plusDays(2), today.plusDays(10));
		service = new com.cinema.management.cinema.showtime.ShowtimeService(jdbcTemplate);
	}

	@Test
	void rejectsShowtimeStartingBeforeMovieReleaseDate() {
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
		ShowtimeRequest request = new ShowtimeRequest(
				1L, 1L,
				today.plusDays(1).atTime(10, 0).atOffset(ZoneOffset.ofHours(7)),
				100000L, 150000L);

		ApiException exception = assertThrows(ApiException.class, () -> service.createShowtime(request));

		assertEquals(400, exception.getStatus().value());
	}

	@Test
	void allowsShowtimeOnMovieReleaseDate() {
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
		ShowtimeRequest request = new ShowtimeRequest(
				1L, 1L,
				today.plusDays(2).atTime(10, 0).atOffset(ZoneOffset.ofHours(7)),
				100000L, 150000L);

		Map<String, Object> showtime = service.createShowtime(request);

		assertEquals("SCHEDULED", showtime.get("status"));
	}

	@Test
	void rejectsShowtimeAfterMovieShowingEndDate() {
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
		ShowtimeRequest request = new ShowtimeRequest(
				1L, 1L,
				today.plusDays(11).atTime(10, 0).atOffset(ZoneOffset.ofHours(7)),
				100000L, 150000L);

		ApiException exception = assertThrows(ApiException.class, () -> service.createShowtime(request));

		assertEquals(400, exception.getStatus().value());
		assertEquals("Suất chiếu phải nằm trong khoảng thời gian chiếu của phim", exception.getMessage());
	}
}
