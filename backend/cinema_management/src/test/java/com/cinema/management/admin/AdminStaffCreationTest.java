package com.cinema.management.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import com.cinema.management.auth.EmailAlreadyExistsException;
import com.cinema.management.common.CinemaDtos.StaffRequest;

class AdminStaffCreationTest {

	private JdbcTemplate jdbcTemplate;
	private BCryptPasswordEncoder passwordEncoder;
	private com.cinema.management.admin.staff.StaffManagementService service;

	@BeforeEach
	void setUp() {
		DriverManagerDataSource dataSource = new DriverManagerDataSource(
				"jdbc:h2:mem:admin_staff_creation_test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
				"sa", "");
		jdbcTemplate = new JdbcTemplate(dataSource);
		jdbcTemplate.execute("DROP ALL OBJECTS");
		jdbcTemplate.execute("""
				CREATE TABLE users (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, email VARCHAR(190), full_name VARCHAR(100),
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
		jdbcTemplate.update("INSERT INTO roles (id, role_code) VALUES (1, 'STAFF')");
		jdbcTemplate.update("INSERT INTO cinemas (id, name, status) VALUES (1, 'Rạp 1', 'ACTIVE')");
		passwordEncoder = new BCryptPasswordEncoder();
		service = new com.cinema.management.admin.staff.StaffManagementService(jdbcTemplate, passwordEncoder);
	}

	@Test
	void createsStaffAccountWithAdminProvidedPassword() {
		Map<String, Object> created = service.createStaff(new StaffRequest(
				"Nhân Viên Mới", "staff.new@example.com", "0900000099", "staff-password-123", 1L));

		String storedPassword = jdbcTemplate.queryForObject(
				"SELECT password FROM users WHERE email = ?", String.class, "staff.new@example.com");
		assertTrue(passwordEncoder.matches("staff-password-123", storedPassword));
		assertFalse(created.containsKey("temporaryPassword"));
		assertEquals("staff.new@example.com", created.get("email"));
		assertEquals("Rạp 1", created.get("cinema_name"));
	}

	@Test
	void createsStaffAccountWithoutCinema() {
		Map<String, Object> created = service.createStaff(new StaffRequest(
				"Nhân Viên Tự Do", "staff.free@example.com", "0900000098", "staff-password-456", null));

		assertEquals("staff.free@example.com", created.get("email"));
		assertEquals(null, created.get("cinema_id"));
		assertEquals(null, created.get("cinema_name"));
	}

	@Test
	void rejectsDuplicateEmailAndPhoneWhenCreatingStaff() {
		service.createStaff(new StaffRequest(
				"Nhân Viên Một", "staff.dup@example.com", "0900000011", "staff-password-123", 1L));

		EmailAlreadyExistsException emailError = assertThrows(EmailAlreadyExistsException.class,
				() -> service.createStaff(new StaffRequest(
						"Nhân Viên Hai", "STAFF.DUP@example.com", "0900000012", "staff-password-123", 1L)));
		assertTrue(emailError.getMessage().contains("Email"));

		EmailAlreadyExistsException phoneError = assertThrows(EmailAlreadyExistsException.class,
				() -> service.createStaff(new StaffRequest(
						"Nhân Viên Ba", "staff.other@example.com", "0900000011", "staff-password-123", 1L)));
		assertTrue(phoneError.getMessage().contains("điện thoại"));
		assertEquals(1, jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM users WHERE email IN ('staff.dup@example.com', 'staff.other@example.com')",
				Integer.class));
	}
}
