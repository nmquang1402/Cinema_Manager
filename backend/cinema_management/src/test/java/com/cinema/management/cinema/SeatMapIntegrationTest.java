package com.cinema.management.cinema;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:cinema_test_seatmap;MODE=MySQL;DB_CLOSE_DELAY=-1")
public class SeatMapIntegrationTest {

	private static final long SHOWTIME_ID = 83001;
	private static final long AUDITORIUM_ID = 83002;
	private static final long SEAT_TYPE_ID = 83003;
	private static final long FIRST_SEAT_ID = 83101;
	private static final long FIRST_SHOWTIME_SEAT_ID = 83201;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@BeforeEach
	void createFiveBySixShowtime() {
		jdbcTemplate.execute("""
				CREATE ALIAS IF NOT EXISTS UTC_TIMESTAMP
				FOR "com.cinema.management.cinema.SeatMapIntegrationTest.utcTimestamp"
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS showtimes (
					id BIGINT PRIMARY KEY, auditorium_id BIGINT, regular_price_vnd BIGINT,
					vip_price_vnd BIGINT, starts_at TIMESTAMP, status VARCHAR(32)
				)
				""");
		jdbcTemplate.execute("""
				ALTER TABLE showtimes ADD COLUMN IF NOT EXISTS auditorium_id BIGINT
				""");
		jdbcTemplate.execute("""
				ALTER TABLE showtimes ADD COLUMN IF NOT EXISTS regular_price_vnd BIGINT
				""");
		jdbcTemplate.execute("""
				ALTER TABLE showtimes ADD COLUMN IF NOT EXISTS vip_price_vnd BIGINT
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS auditoriums (
					id BIGINT PRIMARY KEY, seat_rows INT NOT NULL, seat_columns INT NOT NULL
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS seat_types (
					id BIGINT PRIMARY KEY, type_code VARCHAR(32) NOT NULL
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS seats (
					id BIGINT PRIMARY KEY, seat_row VARCHAR(3), seat_number INT,
					seat_code VARCHAR(10), seat_type_id BIGINT, status VARCHAR(32)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS showtime_seats (
					id BIGINT PRIMARY KEY, showtime_id BIGINT, seat_id BIGINT,
					status VARCHAR(32), active_booking_id BIGINT, hold_expires_at TIMESTAMP
				)
				""");
		jdbcTemplate.execute("""
				ALTER TABLE showtime_seats ADD COLUMN IF NOT EXISTS seat_id BIGINT
				""");

		jdbcTemplate.update("DELETE FROM showtime_seats WHERE id BETWEEN ? AND ?",
				FIRST_SHOWTIME_SEAT_ID, FIRST_SHOWTIME_SEAT_ID + 29);
		jdbcTemplate.update("DELETE FROM seats WHERE id BETWEEN ? AND ?", FIRST_SEAT_ID, FIRST_SEAT_ID + 29);
		jdbcTemplate.update("DELETE FROM showtimes WHERE id = ?", SHOWTIME_ID);
		jdbcTemplate.update("DELETE FROM auditoriums WHERE id = ?", AUDITORIUM_ID);
		jdbcTemplate.update("DELETE FROM seat_types WHERE id = ?", SEAT_TYPE_ID);
		jdbcTemplate.update("INSERT INTO auditoriums (id, seat_rows, seat_columns) VALUES (?, 5, 6)", AUDITORIUM_ID);
		jdbcTemplate.update("INSERT INTO seat_types (id, type_code) VALUES (?, 'REGULAR')", SEAT_TYPE_ID);
		jdbcTemplate.update("""
				INSERT INTO showtimes
					(id, auditorium_id, regular_price_vnd, vip_price_vnd, starts_at, status)
				VALUES (?, ?, 100000, 150000, ?, 'SCHEDULED')
				""", SHOWTIME_ID, AUDITORIUM_ID,
				Timestamp.valueOf(LocalDateTime.now(ZoneOffset.UTC).plusDays(1)));

		for (int index = 0; index < 30; index++) {
			String row = String.valueOf((char) ('A' + index / 6));
			int number = index % 6 + 1;
			long seatId = FIRST_SEAT_ID + index;
			jdbcTemplate.update("""
					INSERT INTO seats (id, seat_row, seat_number, seat_code, seat_type_id, status)
					VALUES (?, ?, ?, ?, ?, 'ACTIVE')
					""", seatId, row, number, row + number, SEAT_TYPE_ID);
			jdbcTemplate.update("""
					INSERT INTO showtime_seats (id, showtime_id, seat_id, status)
					VALUES (?, ?, ?, ?)
					""", FIRST_SHOWTIME_SEAT_ID + index, SHOWTIME_ID, seatId,
					index == 8 ? "BOOKED" : "AVAILABLE");
		}
	}

	@Test
	void returnsConfiguredDimensionsAndLiveSeatStatus() throws Exception {
		mockMvc.perform(get("/api/customer/showtimes/{showtimeId}/seats", SHOWTIME_ID)
				.with(user("seat-customer").roles("CUSTOMER")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.seat_rows").value(5))
				.andExpect(jsonPath("$.seat_columns").value(6))
				.andExpect(jsonPath("$.seats.length()").value(30))
				.andExpect(jsonPath("$.seats[0].SEAT_CODE").value("A1"))
				.andExpect(jsonPath("$.seats[0].STATUS").value("AVAILABLE"))
				.andExpect(jsonPath("$.seats[8].SEAT_CODE").value("B3"))
				.andExpect(jsonPath("$.seats[8].STATUS").value("BOOKED"));
	}

	public static Timestamp utcTimestamp() {
		return Timestamp.valueOf(LocalDateTime.now(ZoneOffset.UTC));
	}
}
