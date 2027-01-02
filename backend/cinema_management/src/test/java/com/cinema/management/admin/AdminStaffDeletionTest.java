package com.cinema.management.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import com.cinema.management.common.ApiException;

class AdminStaffDeletionTest {

	private JdbcTemplate jdbcTemplate;
	private com.cinema.management.admin.staff.StaffManagementService service;

	@BeforeEach
	void setUp() {
		DriverManagerDataSource dataSource = new DriverManagerDataSource(
				"jdbc:h2:mem:admin_staff_deletion_test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
				"sa", "");
		jdbcTemplate = new JdbcTemplate(dataSource);
		jdbcTemplate.execute("DROP ALL OBJECTS");
		jdbcTemplate.execute("""
				CREATE TABLE users (
					id BIGINT PRIMARY KEY, email VARCHAR(190), full_name VARCHAR(100),
					phone VARCHAR(20), password VARCHAR(255), status VARCHAR(16), created_at TIMESTAMP
				)
				""");
		jdbcTemplate.execute("CREATE TABLE roles (id BIGINT PRIMARY KEY, role_code VARCHAR(32))");
		jdbcTemplate.execute("CREATE TABLE user_roles (user_id BIGINT, role_id BIGINT)");
		jdbcTemplate.execute("""
				CREATE TABLE staff_profiles (
					user_id BIGINT PRIMARY KEY, staff_code VARCHAR(32), cinema_id BIGINT
				)
				""");
		jdbcTemplate.execute("CREATE TABLE cinemas (id BIGINT PRIMARY KEY, name VARCHAR(150), status VARCHAR(16))");
		jdbcTemplate.execute("CREATE TABLE staff_shifts (id BIGINT, staff_user_id BIGINT)");
		jdbcTemplate.execute("CREATE TABLE ticket_checkins (id BIGINT, staff_user_id BIGINT)");
		jdbcTemplate.execute("CREATE TABLE bookings (id BIGINT, user_id BIGINT, sold_by_staff_user_id BIGINT)");
		jdbcTemplate.execute("CREATE TABLE tickets (id BIGINT, current_owner_id BIGINT)");
		jdbcTemplate.execute("CREATE TABLE movie_favorites (user_id BIGINT, movie_id BIGINT)");
		jdbcTemplate.update("INSERT INTO roles (id, role_code) VALUES (1, 'STAFF'), (2, 'ADMIN')");
		jdbcTemplate.update("INSERT INTO cinemas (id, name, status) VALUES (1, 'Rạp 1', 'ACTIVE')");
		jdbcTemplate.update("""
				INSERT INTO users (id, email, full_name, phone, password, status)
				VALUES (10, 'staff@example.com', 'Nhân viên', '0900000010', 'x', 'ACTIVE')
				""");
		jdbcTemplate.update("INSERT INTO user_roles (user_id, role_id) VALUES (10, 1)");
		jdbcTemplate.update("INSERT INTO staff_profiles (user_id, staff_code, cinema_id) VALUES (10, 'STF-10', NULL)");
		service = new com.cinema.management.admin.staff.StaffManagementService(jdbcTemplate, new BCryptPasswordEncoder());
	}

	@Test
	void deletesStaffAccountWithoutActivity() {
		service.deleteStaff(10L);

		assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users WHERE id = 10", Integer.class));
		assertEquals(0, jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM staff_profiles WHERE user_id = 10", Integer.class));
		assertEquals(0, jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM user_roles WHERE user_id = 10", Integer.class));
	}

	@Test
	void rejectsDeletingStaffWithShiftHistory() {
		jdbcTemplate.update("INSERT INTO staff_shifts (id, staff_user_id) VALUES (1, 10)");

		ApiException exception = assertThrows(ApiException.class, () -> service.deleteStaff(10L));

		assertEquals(409, exception.getStatus().value());
		assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users WHERE id = 10", Integer.class));
	}

	@Test
	void rejectsDeletingAdminAccount() {
		jdbcTemplate.update("INSERT INTO user_roles (user_id, role_id) VALUES (10, 2)");

		ApiException exception = assertThrows(ApiException.class, () -> service.deleteStaff(10L));

		assertEquals(409, exception.getStatus().value());
	}
}
