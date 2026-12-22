package com.cinema.management.admin;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.cinema.management.auth.EmailAlreadyExistsException;
import com.cinema.management.common.ApiException;
import com.cinema.management.common.CinemaDtos.AccountStatusRequest;
import com.cinema.management.common.CinemaDtos.StaffRequest;
import com.cinema.management.common.CinemaDtos.StaffUpdateRequest;

@Service
public class AdminManagementService {

	private final JdbcTemplate jdbcTemplate;
	private final PasswordEncoder passwordEncoder;

	public AdminManagementService(JdbcTemplate jdbcTemplate, PasswordEncoder passwordEncoder) {
		this.jdbcTemplate = jdbcTemplate;
		this.passwordEncoder = passwordEncoder;
	}

	public List<Map<String, Object>> users(String search, String role, String status) {
		StringBuilder sql = new StringBuilder("""
				SELECT u.id, u.full_name, u.email, u.phone, u.status, u.created_at,
					GROUP_CONCAT(DISTINCT r.role_code ORDER BY r.role_code) AS roles,
					MAX(sp.staff_code) AS staff_code, MAX(sp.cinema_id) AS cinema_id,
					MAX(c.name) AS cinema_name
				FROM users u
				LEFT JOIN user_roles ur ON ur.user_id = u.id
				LEFT JOIN roles r ON r.id = ur.role_id
				LEFT JOIN staff_profiles sp ON sp.user_id = u.id
				LEFT JOIN cinemas c ON c.id = sp.cinema_id
				WHERE 1 = 1
				""");
		List<Object> args = new ArrayList<>();
		if (search != null && !search.isBlank()) {
			String pattern = "%" + search.trim() + "%";
			sql.append(" AND (u.full_name LIKE ? OR u.email LIKE ? OR u.phone LIKE ?)");
			args.add(pattern);
			args.add(pattern);
			args.add(pattern);
		}
		if (role != null && !role.isBlank()) {
			sql.append("""
					 AND EXISTS (
						SELECT 1 FROM user_roles filtered_ur
						JOIN roles filtered_role ON filtered_role.id = filtered_ur.role_id
						WHERE filtered_ur.user_id = u.id AND filtered_role.role_code = ?
					 )
					""");
			args.add(role.trim().toUpperCase(Locale.ROOT));
		}
		if (status != null && !status.isBlank()) {
			String normalized = status.trim().toUpperCase(Locale.ROOT);
			if (!List.of("ACTIVE", "LOCKED").contains(normalized)) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "Trạng thái tài khoản không hợp lệ");
			}
			sql.append(" AND u.status = ?");
			args.add(normalized);
		}
		sql.append(" GROUP BY u.id ORDER BY u.created_at DESC");
		return jdbcTemplate.queryForList(sql.toString(), args.toArray());
	}

	public List<Map<String, Object>> staff(String search, String status) {
		return users(search, "STAFF", status);
	}

	public List<Map<String, Object>> customers(String search, String status) {
		return users(search, "CUSTOMER", status);
	}

	@Transactional
	public Map<String, Object> createStaff(StaffRequest request) {
		String email = request.email().trim().toLowerCase(Locale.ROOT);
		String phone = request.phone().trim();
		if (jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users WHERE email = ?", Integer.class, email) > 0) {
			throw new EmailAlreadyExistsException();
		}
		if (jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users WHERE phone = ?", Integer.class, phone) > 0) {
			throw new EmailAlreadyExistsException("Số điện thoại này đã được đăng ký");
		}
		if (request.cinemaId() != null && jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM cinemas WHERE id = ? AND status = 'ACTIVE'
				""", Integer.class, request.cinemaId()) == 0) {
			throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy rạp đang hoạt động");
		}

		KeyHolder userKey = new GeneratedKeyHolder();
		LocalDateTime createdAt = LocalDateTime.now(ZoneOffset.UTC);
		jdbcTemplate.update(connection -> {
			var statement = connection.prepareStatement("""
					INSERT INTO users (email, full_name, phone, password, status, created_at)
					VALUES (?, ?, ?, ?, 'ACTIVE', ?)
					""", java.sql.Statement.RETURN_GENERATED_KEYS);
			statement.setString(1, email);
			statement.setString(2, request.fullName().trim());
			statement.setString(3, phone);
			statement.setString(4, passwordEncoder.encode(request.password()));
			statement.setObject(5, createdAt);
			return statement;
		}, userKey);
		long userId = id(userKey);
		long staffRoleId = jdbcTemplate.queryForObject(
				"SELECT id FROM roles WHERE role_code = 'STAFF'", Long.class);
		jdbcTemplate.update("INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)", userId, staffRoleId);
		String staffCode = "STF-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase(Locale.ROOT);
		jdbcTemplate.update("""
				INSERT INTO staff_profiles (user_id, staff_code, cinema_id)
				VALUES (?, ?, ?)
				""", userId, staffCode, request.cinemaId());
		return staffById(userId);
	}

	@Transactional
	public void deleteStaff(long userId) {
		List<Map<String, Object>> staff = jdbcTemplate.queryForList("""
				SELECT u.id, EXISTS (
					SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id
					WHERE ur.user_id = u.id AND r.role_code = 'ADMIN'
				) AS is_admin
				FROM users u
				JOIN staff_profiles sp ON sp.user_id = u.id
				WHERE u.id = ?
				""", userId);
		if (staff.isEmpty()) {
			throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy nhân viên");
		}
		Object adminFlag = staff.getFirst().get("is_admin");
		boolean isAdmin = adminFlag instanceof Boolean bool
				? bool
				: ((Number) adminFlag).intValue() != 0;
		if (isAdmin) {
			throw new ApiException(HttpStatus.CONFLICT, "Không thể xóa tài khoản quản trị viên");
		}
		if (hasStaffActivity(userId)) {
			throw new ApiException(HttpStatus.CONFLICT,
					"Không thể xóa tài khoản nhân viên đã có dữ liệu làm việc hoặc giao dịch");
		}
		jdbcTemplate.update("DELETE FROM movie_favorites WHERE user_id = ?", userId);
		jdbcTemplate.update("DELETE FROM user_roles WHERE user_id = ?", userId);
		jdbcTemplate.update("DELETE FROM staff_profiles WHERE user_id = ?", userId);
		jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
	}

	private boolean hasStaffActivity(long userId) {
		return count("SELECT COUNT(*) FROM staff_shifts WHERE staff_user_id = ?", userId) > 0
				|| count("SELECT COUNT(*) FROM ticket_checkins WHERE staff_user_id = ?", userId) > 0
				|| count("SELECT COUNT(*) FROM bookings WHERE user_id = ? OR sold_by_staff_user_id = ?",
						userId, userId) > 0
				|| count("SELECT COUNT(*) FROM tickets WHERE current_owner_id = ?", userId) > 0;
	}

	private int count(String sql, Object... args) {
		Integer value = jdbcTemplate.queryForObject(sql, Integer.class, args);
		return value == null ? 0 : value;
	}

	@Transactional
	public Map<String, Object> updateStaff(long userId, StaffUpdateRequest request) {
		if (jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM users u
				JOIN staff_profiles sp ON sp.user_id = u.id
				WHERE u.id = ?
				""", Integer.class, userId) == 0) {
			throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy nhân viên");
		}
		if (jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM cinemas WHERE id = ? AND status = 'ACTIVE'
				""", Integer.class, request.cinemaId()) == 0) {
			throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy rạp đang hoạt động");
		}
		if (jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users WHERE phone = ? AND id <> ?",
				Integer.class, request.phone().trim(), userId) > 0) {
			throw new EmailAlreadyExistsException("Số điện thoại này đã được đăng ký");
		}
		jdbcTemplate.update("UPDATE users SET full_name = ?, phone = ? WHERE id = ?",
				request.fullName().trim(), request.phone().trim(), userId);
		jdbcTemplate.update("UPDATE staff_profiles SET cinema_id = ? WHERE user_id = ?",
				request.cinemaId(), userId);
		return staffById(userId);
	}

	@Transactional
	public Map<String, Object> updateAccountStatus(
			long actorId,
			long targetId,
			AccountStatusRequest request) {
		if (request.locked() && actorId == targetId) {
			throw new ApiException(HttpStatus.CONFLICT, "Không thể khóa tài khoản đang đăng nhập");
		}
		List<Map<String, Object>> target = jdbcTemplate.queryForList("""
				SELECT u.id, u.status, EXISTS (
					SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id
					WHERE ur.user_id = u.id AND r.role_code = 'STAFF'
				) AS is_staff
				FROM users u WHERE u.id = ? FOR UPDATE
				""", targetId);
		if (target.isEmpty()) {
			throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản");
		}
		boolean isStaff = ((Number) target.getFirst().get("is_staff")).intValue() != 0;
		if (request.locked() && isStaff
				&& jdbcTemplate.queryForObject("""
						SELECT COUNT(*) FROM staff_shifts
						WHERE staff_user_id = ? AND status = 'IN_PROGRESS'
						""", Integer.class, targetId) > 0) {
			throw new ApiException(HttpStatus.CONFLICT, "Không thể khóa nhân viên đang trong ca làm");
		}
		String newStatus = request.locked() ? "LOCKED" : "ACTIVE";
		jdbcTemplate.update("UPDATE users SET status = ? WHERE id = ?", newStatus, targetId);
		if (request.locked()) {
			jdbcTemplate.update("""
					UPDATE bookings SET status = 'CANCELLED', expires_at = NULL
					WHERE user_id = ? AND status = 'PENDING'
					""", targetId);
			jdbcTemplate.update("""
					UPDATE showtime_seats ss
					JOIN bookings b ON b.id = ss.active_booking_id
					SET ss.status = 'AVAILABLE', ss.active_booking_id = NULL, ss.hold_expires_at = NULL
					WHERE b.user_id = ? AND ss.status = 'HELD'
					""", targetId);
			jdbcTemplate.update("""
					UPDATE payment_transactions pt
					JOIN bookings b ON b.id = pt.booking_id
					SET pt.status = 'CANCELLED'
					WHERE b.user_id = ? AND pt.status = 'PENDING'
					""", targetId);
		}
		return accountById(targetId);
	}

	public Map<String, Object> revenueReport(LocalDate from, LocalDate to) {
		if (from.isAfter(to)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Ngày bắt đầu phải trước hoặc bằng ngày kết thúc");
		}
		Map<String, Object> totals = jdbcTemplate.queryForMap("""
				SELECT COUNT(*) AS successful_payments,
					COALESCE(SUM(pt.amount_vnd), 0) AS revenue_vnd
				FROM payment_transactions pt
				JOIN bookings b ON b.id = pt.booking_id
				WHERE pt.transaction_type = 'PAYMENT'
					AND pt.status = 'SUCCESS'
					AND DATE(pt.created_at) BETWEEN ? AND ?
				""", from, to);
		List<Map<String, Object>> byDay = jdbcTemplate.queryForList("""
				SELECT DATE(pt.created_at) AS revenue_date,
					COUNT(*) AS successful_payments, SUM(pt.amount_vnd) AS revenue_vnd
				FROM payment_transactions pt
				JOIN bookings b ON b.id = pt.booking_id
				WHERE pt.transaction_type = 'PAYMENT'
					AND pt.status = 'SUCCESS'
					AND DATE(pt.created_at) BETWEEN ? AND ?
				GROUP BY DATE(pt.created_at) ORDER BY revenue_date
				""", from, to);
		List<Map<String, Object>> byMovie = jdbcTemplate.queryForList("""
				SELECT m.id AS movie_id, m.title,
					COUNT(*) AS successful_payments, SUM(pt.amount_vnd) AS revenue_vnd
				FROM payment_transactions pt
				JOIN bookings b ON b.id = pt.booking_id
				JOIN showtimes st ON st.id = b.showtime_id
				JOIN movies m ON m.id = st.movie_id
				WHERE pt.transaction_type = 'PAYMENT'
					AND pt.status = 'SUCCESS'
					AND DATE(pt.created_at) BETWEEN ? AND ?
				GROUP BY m.id ORDER BY revenue_vnd DESC
				""", from, to);
		return Map.of("from", from, "to", to, "totals", totals, "byDay", byDay, "byMovie", byMovie);
	}

	private Map<String, Object> staffById(long userId) {
		return one("""
				SELECT u.id, u.full_name, u.email, u.phone, u.status, sp.staff_code,
					sp.cinema_id, c.name AS cinema_name
				FROM users u
				JOIN staff_profiles sp ON sp.user_id = u.id
				LEFT JOIN cinemas c ON c.id = sp.cinema_id
				WHERE u.id = ?
				""", userId, "Không tìm thấy nhân viên");
	}

	private Map<String, Object> accountById(long userId) {
		return one("""
				SELECT u.id, u.full_name, u.email, u.phone, u.status,
					GROUP_CONCAT(DISTINCT r.role_code ORDER BY r.role_code) AS roles
				FROM users u
				LEFT JOIN user_roles ur ON ur.user_id = u.id
				LEFT JOIN roles r ON r.id = ur.role_id
				WHERE u.id = ? GROUP BY u.id
				""", userId, "Không tìm thấy tài khoản");
	}

	private Map<String, Object> one(String sql, long id, String notFoundMessage) {
		List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, id);
		if (rows.isEmpty()) {
			throw new ApiException(HttpStatus.NOT_FOUND, notFoundMessage);
		}
		return rows.getFirst();
	}

	private static long id(KeyHolder holder) {
		Number id = holder.getKey();
		if (id == null) {
			throw new IllegalStateException("Không thể tạo mã nhân viên");
		}
		return id.longValue();
	}
}
