package com.cinema.management.cinema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import com.cinema.management.common.ApiException;
import com.cinema.management.common.CinemaDtos.AuditoriumRequest;
import com.cinema.management.common.CinemaDtos.AuditoriumUpdateRequest;
import com.cinema.management.common.CinemaDtos.CinemaRequest;

class DuplicateCinemaAndAuditoriumTest {

	private JdbcTemplate jdbcTemplate;
	private CinemaService cinemaService;
	private com.cinema.management.cinema.auditorium.AuditoriumService auditoriumService;

	@BeforeEach
	void setUp() {
		DriverManagerDataSource dataSource = new DriverManagerDataSource(
				"jdbc:h2:mem:unique_cinema_auditorium_test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
				"sa", "");
		jdbcTemplate = new JdbcTemplate(dataSource);
		jdbcTemplate.execute("DROP ALL OBJECTS");
		jdbcTemplate.execute("""
				CREATE TABLE cinemas (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(150), address VARCHAR(500),
					phone VARCHAR(20), status VARCHAR(16), created_at TIMESTAMP
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE auditoriums (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, cinema_id BIGINT, name VARCHAR(80),
					seat_rows INT, seat_columns INT, status VARCHAR(16)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE seat_types (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, type_code VARCHAR(30), type_name VARCHAR(80)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE seats (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, auditorium_id BIGINT, seat_type_id BIGINT,
					seat_row VARCHAR(3), seat_number INT, seat_code VARCHAR(10), status VARCHAR(16)
				)
				""");
		jdbcTemplate.update("INSERT INTO seat_types (id, type_code, type_name) VALUES (1, 'REGULAR', 'Thường')");
		jdbcTemplate.update("INSERT INTO seat_types (id, type_code, type_name) VALUES (2, 'VIP', 'VIP')");
		cinemaService = new CinemaService(jdbcTemplate);
		auditoriumService = new com.cinema.management.cinema.auditorium.AuditoriumService(jdbcTemplate);
	}

	@Test
	void rejectsCinemaAtSameAddressIgnoringCaseAndSpaces() {
		cinemaService.createCinema(new CinemaRequest("Rạp 1", "123 Đường NMQ", "0900000001", "ACTIVE"));

		ApiException exception = assertThrows(ApiException.class, () -> cinemaService.createCinema(
				new CinemaRequest("Rạp 2", "  123 đường nmq  ", "0900000002", "ACTIVE")));

		assertEquals(409, exception.getStatus().value());
		assertTrue(exception.getMessage().contains("địa điểm"));
		assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cinemas", Integer.class));
	}

	@Test
	void allowsDifferentCinemaAddressesAndUpdatingCinemaKeepingOwnAddress() {
		Long firstId = ((Number) cinemaService.createCinema(new CinemaRequest(
				"Rạp 1", "123 Đường A", "0900000001", "ACTIVE")).get("id")).longValue();
		cinemaService.createCinema(new CinemaRequest("Rạp 2", "456 Đường B", "0900000002", "ACTIVE"));

		cinemaService.updateCinema(firstId, new CinemaRequest("Rạp 1 mới", "123 Đường A", "0900000001", "ACTIVE"));

		ApiException exception = assertThrows(ApiException.class, () -> cinemaService.updateCinema(
				firstId, new CinemaRequest("Rạp 1 mới", "456 Đường B", "0900000001", "ACTIVE")));
		assertEquals(409, exception.getStatus().value());
	}

	@Test
	void rejectsDuplicateAuditoriumNameInSameCinema() {
		long firstCinemaId = ((Number) cinemaService.createCinema(new CinemaRequest(
				"Rạp 1", "123 Đường A", null, "ACTIVE")).get("id")).longValue();
		long secondCinemaId = ((Number) cinemaService.createCinema(new CinemaRequest(
				"Rạp 2", "456 Đường B", null, "ACTIVE")).get("id")).longValue();
		auditoriumService.createAuditorium(new AuditoriumRequest(firstCinemaId, "Phòng 1", 1, 2, null));

		ApiException exception = assertThrows(ApiException.class, () -> auditoriumService.createAuditorium(
				new AuditoriumRequest(firstCinemaId, "  phòng 1 ", 1, 2, null)));

		assertEquals(409, exception.getStatus().value());
		assertTrue(exception.getMessage().contains("phòng chiếu"));
		auditoriumService.createAuditorium(new AuditoriumRequest(secondCinemaId, "Phòng 1", 1, 2, null));
	}

	@Test
	void rejectsRenamingAuditoriumToExistingRoomCodeInSameCinema() {
		long cinemaId = ((Number) cinemaService.createCinema(new CinemaRequest(
				"Rạp 1", "123 Đường A", null, "ACTIVE")).get("id")).longValue();
		long firstRoomId = ((Number) auditoriumService.createAuditorium(
				new AuditoriumRequest(cinemaId, "Phòng 1", 1, 2, null)).get("id")).longValue();
		long secondRoomId = ((Number) auditoriumService.createAuditorium(
				new AuditoriumRequest(cinemaId, "Phòng 2", 1, 2, null)).get("id")).longValue();

		ApiException exception = assertThrows(ApiException.class, () -> auditoriumService.updateAuditorium(
				secondRoomId, new AuditoriumUpdateRequest("phòng 1", "ACTIVE")));
		assertEquals(409, exception.getStatus().value());
		auditoriumService.updateAuditorium(firstRoomId, new AuditoriumUpdateRequest("Phòng 1", "ACTIVE"));
	}
}
