package com.cinema.management.booking;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.annotation.PostConstruct;

import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.cinema.management.common.ApiException;
import com.cinema.management.common.CinemaDtos.BookingRequest;
import com.cinema.management.common.CinemaDtos.CounterSaleRequest;

@Service
public class BookingService {

	private static final SecureRandom RANDOM = new SecureRandom();
	private final JdbcTemplate jdbcTemplate;
	private final PaymentProviderService paymentProviderService;
	private final boolean paymentSimulationEnabled;

	public BookingService(
			JdbcTemplate jdbcTemplate,
			PaymentProviderService paymentProviderService,
			@Value("${app.payment.simulation-enabled:true}") boolean paymentSimulationEnabled) {
		this.jdbcTemplate = jdbcTemplate;
		this.paymentProviderService = paymentProviderService;
		this.paymentSimulationEnabled = paymentSimulationEnabled;
	}

	@PostConstruct
	void ensurePaymentUrlColumns() {
		if (jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM information_schema.tables
				WHERE LOWER(table_name) = 'payment_transactions'
				""", Integer.class) == 0) {
			return;
		}
		for (String column : List.of("checkout_url", "qr_image_url")) {
			Integer count = jdbcTemplate.queryForObject("""
					SELECT COUNT(*) FROM information_schema.columns
					WHERE LOWER(table_name) = 'payment_transactions'
						AND LOWER(column_name) = ?
					""", Integer.class, column);
			if (count == null || count == 0) {
				String sql = "ALTER TABLE payment_transactions ADD COLUMN " + column + " VARCHAR(2048) NULL";
				jdbcTemplate.execute(sql);
			}
		}
		ensureSepayProviderType();
	}

	@PostConstruct
	void ensureBookingColumns() {
		if (jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM information_schema.tables
				WHERE LOWER(table_name) = 'bookings'
				""", Integer.class) == 0) {
			return;
		}
		addColumnIfMissing("bookings", "buyer_name", "VARCHAR(100) NULL");
		addColumnIfMissing("bookings", "buyer_phone", "VARCHAR(20) NULL");
		addColumnIfMissing("bookings", "sales_channel",
				"ENUM('ONLINE', 'COUNTER') NOT NULL DEFAULT 'ONLINE'");
		addColumnIfMissing("bookings", "sold_by_staff_user_id", "BIGINT NULL");
		makeNullable("bookings", "user_id", "BIGINT NULL");
		if (jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM information_schema.tables
				WHERE LOWER(table_name) = 'tickets'
				""", Integer.class) > 0) {
			makeNullable("tickets", "current_owner_id", "BIGINT NULL");
		}
	}

	private void addColumnIfMissing(String table, String column, String definition) {
		Integer count = jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM information_schema.columns
				WHERE LOWER(table_name) = ? AND LOWER(column_name) = ?
				""", Integer.class, table, column);
		if (count == null || count == 0) {
			jdbcTemplate.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
		}
	}

	private void makeNullable(String table, String column, String definition) {
		String nullable = jdbcTemplate.query("""
				SELECT IS_NULLABLE FROM information_schema.columns
				WHERE LOWER(table_name) = ? AND LOWER(column_name) = ?
				""", resultSet -> resultSet.next() ? resultSet.getString(1) : null, table, column);
		if ("NO".equalsIgnoreCase(nullable)) {
			jdbcTemplate.execute("ALTER TABLE " + table + " MODIFY COLUMN " + column + " " + definition);
		}
	}

	private void ensureSepayProviderType() {
		String columnType = jdbcTemplate.query("""
				SELECT DATA_TYPE FROM information_schema.columns
				WHERE LOWER(table_name) = 'payment_transactions'
					AND LOWER(column_name) = 'provider'
				""", resultSet -> resultSet.next() ? resultSet.getString(1) : null);
		if (columnType == null || !"enum".equalsIgnoreCase(columnType)) {
			return;
		}
		String definition = jdbcTemplate.query("""
				SELECT COLUMN_TYPE FROM information_schema.columns
				WHERE LOWER(table_name) = 'payment_transactions'
					AND LOWER(column_name) = 'provider'
				""", resultSet -> resultSet.next() ? resultSet.getString(1) : "");
		if (definition != null && definition.toUpperCase(Locale.ROOT).contains("'SEPAY'")) {
			return;
		}
		jdbcTemplate.execute("""
				ALTER TABLE payment_transactions
				MODIFY COLUMN provider ENUM('MOMO', 'ZALOPAY', 'SEPAY', 'OTHER') NOT NULL
				""");
	}

	private void ensureCounterSaleSeatsHeld(long bookingId) {
		if (!counterSaleSeatsHeld(bookingId)) {
			throw new ApiException(HttpStatus.CONFLICT, "Ghế của đơn bán vé không còn được giữ");
		}
	}

	private boolean counterSaleSeatsHeld(long bookingId) {
		Integer totalSeats = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM booking_seats WHERE booking_id = ?", Integer.class, bookingId);
		Integer heldSeats = jdbcTemplate.queryForObject("""
				SELECT COUNT(*)
				FROM booking_seats bs
				JOIN showtime_seats ss ON ss.id = bs.showtime_seat_id
				WHERE bs.booking_id = ? AND ss.status = 'HELD'
					AND ss.active_booking_id = bs.booking_id AND ss.hold_expires_at > ?
				""", Integer.class, bookingId, now());
		return totalSeats != null && heldSeats != null && totalSeats > 0 && totalSeats.equals(heldSeats);
	}

	@Transactional
	public Map<String, Object> createBooking(long userId, BookingRequest request) {
		if (new HashSet<>(request.seatIds()).size() != request.seatIds().size()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Danh sách ghế có phần tử trùng lặp");
		}
		Map<String, Object> showtime = one("""
				SELECT st.id, st.auditorium_id, st.status, st.starts_at,
					st.regular_price_vnd, st.vip_price_vnd,
					a.status AS auditorium_status, c.status AS cinema_status
				FROM showtimes st
				JOIN auditoriums a ON a.id = st.auditorium_id
				JOIN cinemas c ON c.id = a.cinema_id
				WHERE st.id = ? FOR UPDATE
				""", request.showtimeId(), "Không tìm thấy suất chiếu");
		if (!"SCHEDULED".equals(showtime.get("status"))
				|| !"ACTIVE".equals(showtime.get("auditorium_status"))
				|| !"ACTIVE".equals(showtime.get("cinema_status"))
				|| !localTime(showtime.get("starts_at")).isAfter(now())) {
			throw new ApiException(HttpStatus.CONFLICT, "Suất chiếu không còn nhận đặt vé");
		}

		String placeholders = String.join(",", java.util.Collections.nCopies(request.seatIds().size(), "?"));
		List<Object> parameters = new ArrayList<>();
		parameters.add(request.showtimeId());
		parameters.addAll(request.seatIds());
		List<Map<String, Object>> seats = jdbcTemplate.queryForList("""
				SELECT ss.id AS showtime_seat_id, ss.seat_id, ss.status, ss.active_booking_id,
					ss.hold_expires_at, st.type_code
				FROM showtime_seats ss
				JOIN seats s ON s.id = ss.seat_id
				JOIN seat_types st ON st.id = s.seat_type_id
				WHERE ss.showtime_id = ? AND ss.seat_id IN (%s)
				FOR UPDATE
				""".formatted(placeholders), parameters.toArray());
		if (seats.size() != request.seatIds().size()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Một hoặc nhiều ghế không thuộc suất chiếu này");
		}

		LocalDateTime currentTime = now();
		for (Map<String, Object> seat : seats) {
			String status = (String) seat.get("status");
			LocalDateTime expiry = seat.get("hold_expires_at") == null ? null : localTime(seat.get("hold_expires_at"));
			if ("HELD".equals(status) && expiry != null && !expiry.isAfter(currentTime)) {
				Object oldBookingId = seat.get("active_booking_id");
				if (oldBookingId != null) {
					jdbcTemplate.update("""
							UPDATE bookings SET status = 'EXPIRED', expires_at = NULL
							WHERE id = ? AND status = 'PENDING'
							""", oldBookingId);
					jdbcTemplate.update("""
							UPDATE payment_transactions SET status = 'CANCELLED'
							WHERE booking_id = ? AND status = 'PENDING'
							""", oldBookingId);
				}
				jdbcTemplate.update("""
						UPDATE showtime_seats
						SET status = 'AVAILABLE', active_booking_id = NULL, hold_expires_at = NULL
						WHERE id = ?
						""", seat.get("showtime_seat_id"));
				status = "AVAILABLE";
			}
			if (!"AVAILABLE".equals(status)) {
				throw new ApiException(HttpStatus.CONFLICT, "Một hoặc nhiều ghế vừa được người khác giữ hoặc đặt");
			}
		}

		long total = 0;
		Map<Long, Long> seatPrices = new LinkedHashMap<>();
		for (Map<String, Object> seat : seats) {
			long price = "VIP".equals(seat.get("type_code"))
					? ((Number) showtime.get("vip_price_vnd")).longValue()
					: ((Number) showtime.get("regular_price_vnd")).longValue();
			total = Math.addExact(total, price);
			seatPrices.put(((Number) seat.get("showtime_seat_id")).longValue(), price);
		}
		LocalDateTime expiresAt = currentTime.plusMinutes(10);
		String bookingCode = "LM-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
		long totalAmount = total;
		KeyHolder key = new GeneratedKeyHolder();
		jdbcTemplate.update(connection -> {
			var statement = connection.prepareStatement("""
					INSERT INTO bookings
						(booking_code, user_id, showtime_id, status, total_amount_vnd, expires_at)
					VALUES (?, ?, ?, 'PENDING', ?, ?)
					""", java.sql.Statement.RETURN_GENERATED_KEYS);
			statement.setString(1, bookingCode);
			statement.setLong(2, userId);
			statement.setLong(3, request.showtimeId());
			statement.setLong(4, totalAmount);
			statement.setObject(5, expiresAt);
			return statement;
		}, key);
		long bookingId = id(key);

		for (Map<String, Object> seat : seats) {
			long showtimeSeatId = ((Number) seat.get("showtime_seat_id")).longValue();
			int held = jdbcTemplate.update("""
					UPDATE showtime_seats
					SET status = 'HELD', active_booking_id = ?, hold_expires_at = ?
					WHERE id = ? AND status = 'AVAILABLE'
					""", bookingId, expiresAt, showtimeSeatId);
			if (held != 1) {
				throw new ApiException(HttpStatus.CONFLICT, "Ghế đã được giữ bởi một yêu cầu khác");
			}
			jdbcTemplate.update("""
					INSERT INTO booking_seats (booking_id, showtime_id, showtime_seat_id, price_vnd)
					VALUES (?, ?, ?, ?)
					""", bookingId, request.showtimeId(), showtimeSeatId, seatPrices.get(showtimeSeatId));
		}
		return booking(userId, bookingId);
	}

	@Transactional
	public Map<String, Object> createCounterSale(long staffUserId, CounterSaleRequest request) {
		if (new HashSet<>(request.seatIds()).size() != request.seatIds().size()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Danh sách ghế có phần tử trùng lặp");
		}
		Map<String, Object> shift = activeShift(staffUserId);
		Map<String, Object> showtime = one("""
				SELECT st.id, st.status, st.starts_at, st.regular_price_vnd, st.vip_price_vnd,
					a.id AS auditorium_id, a.status AS auditorium_status,
					c.id AS cinema_id, c.status AS cinema_status
				FROM showtimes st
				JOIN auditoriums a ON a.id = st.auditorium_id
				JOIN cinemas c ON c.id = a.cinema_id
				WHERE st.id = ? FOR UPDATE
				""", request.showtimeId(), "Không tìm thấy suất chiếu");
		if (((Number) showtime.get("cinema_id")).longValue()
				!= ((Number) shift.get("cinema_id")).longValue()) {
			throw forbidden("Suất chiếu không thuộc rạp đang mở ca");
		}
		if (!"SCHEDULED".equals(showtime.get("status"))
				|| !"ACTIVE".equals(showtime.get("auditorium_status"))
				|| !"ACTIVE".equals(showtime.get("cinema_status"))
				|| !localTime(showtime.get("starts_at")).isAfter(now())) {
			throw new ApiException(HttpStatus.CONFLICT, "Suất chiếu không còn nhận đặt vé");
		}

		String placeholders = String.join(",", java.util.Collections.nCopies(request.seatIds().size(), "?"));
		List<Object> parameters = new ArrayList<>();
		parameters.add(request.showtimeId());
		parameters.addAll(request.seatIds());
		List<Map<String, Object>> seats = jdbcTemplate.queryForList("""
				SELECT ss.id AS showtime_seat_id, ss.seat_id, ss.status, ss.active_booking_id,
					ss.hold_expires_at, st.type_code
				FROM showtime_seats ss
				JOIN seats s ON s.id = ss.seat_id
				JOIN seat_types st ON st.id = s.seat_type_id
				WHERE ss.showtime_id = ? AND ss.seat_id IN (%s)
				FOR UPDATE
				""".formatted(placeholders), parameters.toArray());
		if (seats.size() != request.seatIds().size()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Một hoặc nhiều ghế không thuộc suất chiếu này");
		}

		LocalDateTime currentTime = now();
		for (Map<String, Object> seat : seats) {
			String status = (String) seat.get("status");
			LocalDateTime expiry = seat.get("hold_expires_at") == null
					? null
					: localTime(seat.get("hold_expires_at"));
			if ("HELD".equals(status) && expiry != null && !expiry.isAfter(currentTime)) {
				Object oldBookingId = seat.get("active_booking_id");
				if (oldBookingId != null) {
					jdbcTemplate.update("""
							UPDATE bookings SET status = 'EXPIRED', expires_at = NULL
							WHERE id = ? AND status = 'PENDING'
							""", oldBookingId);
					jdbcTemplate.update("""
							UPDATE payment_transactions SET status = 'CANCELLED'
							WHERE booking_id = ? AND status = 'PENDING'
							""", oldBookingId);
				}
				jdbcTemplate.update("""
						UPDATE showtime_seats
						SET status = 'AVAILABLE', active_booking_id = NULL, hold_expires_at = NULL
						WHERE id = ?
						""", seat.get("showtime_seat_id"));
				status = "AVAILABLE";
			}
			if (!"AVAILABLE".equals(status)) {
				throw new ApiException(HttpStatus.CONFLICT, "Một hoặc nhiều ghế vừa được người khác giữ hoặc đặt");
			}
		}

		long totalAmount = 0;
		Map<Long, Long> seatPrices = new LinkedHashMap<>();
		for (Map<String, Object> seat : seats) {
			long price = "VIP".equals(seat.get("type_code"))
					? ((Number) showtime.get("vip_price_vnd")).longValue()
					: ((Number) showtime.get("regular_price_vnd")).longValue();
			totalAmount = Math.addExact(totalAmount, price);
			seatPrices.put(((Number) seat.get("showtime_seat_id")).longValue(), price);
		}

		LocalDateTime expiresAt = currentTime.plusMinutes(10);
		String bookingCode = "LM-" + UUID.randomUUID().toString().replace("-", "")
				.substring(0, 12).toUpperCase(Locale.ROOT);
		KeyHolder key = new GeneratedKeyHolder();
		long finalTotalAmount = totalAmount;
		jdbcTemplate.update(connection -> {
			var statement = connection.prepareStatement("""
					INSERT INTO bookings
						(booking_code, user_id, buyer_name, buyer_phone, sales_channel,
							sold_by_staff_user_id, showtime_id, status, total_amount_vnd, expires_at)
					VALUES (?, NULL, ?, ?, 'COUNTER', ?, ?, 'PENDING', ?, ?)
					""", java.sql.Statement.RETURN_GENERATED_KEYS);
			statement.setString(1, bookingCode);
			statement.setString(2, request.buyerName().trim());
			statement.setString(3, request.buyerPhone().trim());
			statement.setLong(4, staffUserId);
			statement.setLong(5, request.showtimeId());
			statement.setLong(6, finalTotalAmount);
			statement.setObject(7, expiresAt);
			return statement;
		}, key);
		long bookingId = id(key);

		for (Map<String, Object> seat : seats) {
			long showtimeSeatId = ((Number) seat.get("showtime_seat_id")).longValue();
			int held = jdbcTemplate.update("""
					UPDATE showtime_seats
					SET status = 'HELD', active_booking_id = ?, hold_expires_at = ?
					WHERE id = ? AND status = 'AVAILABLE'
					""", bookingId, expiresAt, showtimeSeatId);
			if (held != 1) {
				throw new ApiException(HttpStatus.CONFLICT, "Ghế đã được giữ bởi một yêu cầu khác");
			}
			jdbcTemplate.update("""
					INSERT INTO booking_seats (booking_id, showtime_id, showtime_seat_id, price_vnd)
					VALUES (?, ?, ?, ?)
					""", bookingId, request.showtimeId(), showtimeSeatId, seatPrices.get(showtimeSeatId));
		}
		return Map.of(
				"bookingId", bookingId,
				"bookingCode", bookingCode,
				"status", "PENDING",
				"totalAmountVnd", totalAmount,
				"expiresAt", expiresAt);
	}

	public List<Map<String, Object>> bookings(long userId) {
		return jdbcTemplate.queryForList("""
				SELECT b.id, b.booking_code, b.showtime_id, m.title AS movie_title,
					c.name AS cinema_name, a.name AS auditorium_name,
					b.status, b.total_amount_vnd, b.expires_at, b.created_at
				FROM bookings b
				JOIN showtimes st ON st.id = b.showtime_id
				JOIN movies m ON m.id = st.movie_id
				JOIN auditoriums a ON a.id = st.auditorium_id
				JOIN cinemas c ON c.id = a.cinema_id
				WHERE b.user_id = ? ORDER BY b.created_at DESC
				""", userId);
	}

	public List<Map<String, Object>> tickets(long userId) {
		return jdbcTemplate.queryForList("""
				SELECT t.id AS ticket_id, t.ticket_code, t.status AS ticket_status,
					m.title AS movie_title, st.starts_at, c.name AS cinema_name,
					a.name AS auditorium_name, s.seat_code
				FROM tickets t
				JOIN booking_seats bs ON bs.id = t.booking_seat_id
				JOIN showtime_seats ss ON ss.id = bs.showtime_seat_id
				JOIN showtimes st ON st.id = ss.showtime_id
				JOIN movies m ON m.id = st.movie_id
				JOIN auditoriums a ON a.id = st.auditorium_id
				JOIN cinemas c ON c.id = a.cinema_id
				JOIN seats s ON s.id = ss.seat_id
				WHERE t.current_owner_id = ?
				ORDER BY st.starts_at DESC, t.id DESC
				""", userId);
	}

	@Transactional
	public void cancelBooking(long userId, long bookingId) {
		Map<String, Object> booking = one("""
				SELECT id, status FROM bookings WHERE id = ? AND user_id = ? FOR UPDATE
				""", bookingId, userId, "Không tìm thấy đơn đặt vé");
		if (!"PENDING".equals(booking.get("status"))) {
			throw new ApiException(HttpStatus.CONFLICT, "Chỉ có thể hủy đơn đang chờ thanh toán");
		}
		jdbcTemplate.update("""
				UPDATE bookings SET status = 'CANCELLED', expires_at = NULL WHERE id = ?
				""", bookingId);
		jdbcTemplate.update("""
				UPDATE showtime_seats
				SET status = 'AVAILABLE', active_booking_id = NULL, hold_expires_at = NULL
				WHERE active_booking_id = ? AND status = 'HELD'
				""", bookingId);
		jdbcTemplate.update("""
				UPDATE payment_transactions
				SET status = 'CANCELLED'
				WHERE booking_id = ? AND status = 'PENDING'
				""", bookingId);
	}

	public Map<String, Object> booking(long userId, long bookingId) {
		Map<String, Object> result = one("""
				SELECT b.id, b.booking_code, b.user_id, b.showtime_id, b.status, b.total_amount_vnd,
					b.expires_at, b.created_at, m.title AS movie_title, st.starts_at, st.ends_at,
					c.name AS cinema_name, c.address AS cinema_address, a.name AS auditorium_name
				FROM bookings b
				JOIN showtimes st ON st.id = b.showtime_id
				JOIN movies m ON m.id = st.movie_id
				JOIN auditoriums a ON a.id = st.auditorium_id
				JOIN cinemas c ON c.id = a.cinema_id
				WHERE b.id = ? AND b.user_id = ?
				""", bookingId, userId, "Không tìm thấy đơn đặt vé");
		result.put("seats", jdbcTemplate.queryForList("""
				SELECT s.id AS seat_id, s.seat_code, st.type_code AS seat_type,
					bs.price_vnd, t.id AS ticket_id, t.ticket_code, t.status AS ticket_status
				FROM booking_seats bs
				JOIN showtime_seats ss ON ss.id = bs.showtime_seat_id
				JOIN seats s ON s.id = ss.seat_id
				JOIN seat_types st ON st.id = s.seat_type_id
				LEFT JOIN tickets t ON t.booking_seat_id = bs.id
				WHERE bs.booking_id = ? ORDER BY s.seat_row, s.seat_number
				""", bookingId));
		return result;
	}

	@Transactional
	public Map<String, Object> createBookingPayment(long userId, long bookingId, String requestedProvider) {
		String provider = paymentProvider(requestedProvider);
		Map<String, Object> booking = one("""
				SELECT id, booking_code, status, total_amount_vnd, expires_at
				FROM bookings WHERE id = ? AND user_id = ? FOR UPDATE
				""", bookingId, userId, "Không tìm thấy đơn đặt vé");
		ensurePendingBooking(booking);
		return createProviderPayment(booking, provider, userId);
	}

	@Transactional
	public Map<String, Object> createCounterSalePayment(long staffUserId, long bookingId, String requestedProvider) {
		String provider = paymentProvider(requestedProvider);
		Map<String, Object> sale = counterSale(staffUserId, bookingId, true);
		ensureSaleAtActiveShift(staffUserId, sale);
		ensurePendingBooking(sale);
		ensureCounterSaleSeatsHeld(bookingId);
		return createProviderPayment(sale, provider, staffUserId);
	}

	@Transactional
	public Map<String, Object> counterSalePaymentStatus(long staffUserId, long bookingId, long paymentId) {
		counterSale(staffUserId, bookingId, false);
		Map<String, Object> payment = staffSalePayment(staffUserId, bookingId, paymentId);
		if ("PENDING".equals(payment.get("status"))
				&& ("MOMO".equals(payment.get("provider")) || "ZALOPAY".equals(payment.get("provider")))) {
			try {
				var notification = paymentProviderService.queryPaymentStatus(
						payment.get("provider").toString(),
						payment.get("provider_transaction_code").toString());
				if (notification.isPresent()) {
					confirmProviderPayment(notification.get());
				}
			} catch (RuntimeException ignored) {
				// Keep PENDING so staff polling continues if the payment query endpoint is unreachable.
			}
		}
		return staffSalePayment(staffUserId, bookingId, paymentId);
	}

	@Transactional
	public Map<String, Object> confirmCounterSaleCash(long staffUserId, long bookingId) {
		Map<String, Object> sale = counterSale(staffUserId, bookingId, true);
		ensureSaleAtActiveShift(staffUserId, sale);
		if ("BOOKED".equals(sale.get("status"))) {
			if (jdbcTemplate.queryForObject("""
					SELECT COUNT(*) FROM payment_transactions
					WHERE booking_id = ? AND provider = 'OTHER'
						AND transaction_type = 'PAYMENT' AND status = 'SUCCESS'
					""", Integer.class, bookingId) == 0) {
				throw new ApiException(HttpStatus.CONFLICT, "Đơn đã được thanh toán bằng phương thức khác");
			}
			return counterSaleDetails(sale);
		}
		ensurePendingBooking(sale);
		ensureCounterSaleSeatsHeld(bookingId);
		if (jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM payment_transactions
				WHERE booking_id = ? AND transaction_type = 'PAYMENT' AND status = 'PENDING'
			""", Integer.class, bookingId) > 0) {
			throw new ApiException(HttpStatus.CONFLICT,
					"Đơn đang có giao dịch QR chờ xử lý; hãy kiểm tra trạng thái trước khi nhận tiền mặt");
		}
		jdbcTemplate.update("""
				INSERT INTO payment_transactions
					(booking_id, provider, transaction_type, provider_transaction_code, amount_vnd, status)
				VALUES (?, 'OTHER', 'PAYMENT', ?, ?, 'SUCCESS')
				""", bookingId, "COUNTER-CASH-" + bookingId, sale.get("total_amount_vnd"));
		issueBookingTickets(bookingId);
		Map<String, Object> bookedSale = new LinkedHashMap<>(sale);
		bookedSale.put("status", "BOOKED");
		return counterSaleDetails(bookedSale);
	}

	private Map<String, Object> createProviderPayment(
			Map<String, Object> booking, String provider, long providerUserId) {
		long bookingId = ((Number) booking.get("id")).longValue();
		List<Map<String, Object>> pending = jdbcTemplate.queryForList("""
				SELECT id, provider, provider_transaction_code, amount_vnd, status, qr_code_url, created_at
				FROM payment_transactions
				WHERE booking_id = ? AND transaction_type = 'PAYMENT' AND status = 'PENDING'
				ORDER BY id DESC LIMIT 1
				""", bookingId);
		if (!pending.isEmpty()) {
			Map<String, Object> existing = pending.getFirst();
			if (!provider.equals(existing.get("provider"))) {
				throw new ApiException(HttpStatus.CONFLICT,
						"Đơn đang có giao dịch chờ xử lý bằng phương thức khác");
			}
			return paymentById(((Number) existing.get("id")).longValue());
		}
		String token = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
		String code = switch (provider) {
			case "MOMO" -> "LM-" + bookingId + "-" + token;
			case "SEPAY" -> "SP" + bookingId + token;
			default -> java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"))
					.format(java.time.format.DateTimeFormatter.ofPattern("yyMMdd"))
					+ "_" + bookingId + "_" + token;
		};
		long amount = ((Number) booking.get("total_amount_vnd")).longValue();
		KeyHolder key = new GeneratedKeyHolder();
		jdbcTemplate.update(connection -> {
			var statement = connection.prepareStatement("""
					INSERT INTO payment_transactions
						(booking_id, provider, transaction_type, provider_transaction_code, amount_vnd, status)
					VALUES (?, ?, 'PAYMENT', ?, ?, 'PENDING')
					""", java.sql.Statement.RETURN_GENERATED_KEYS);
			statement.setLong(1, bookingId);
			statement.setString(2, provider);
			statement.setString(3, code);
			statement.setLong(4, amount);
			return statement;
		}, key);
		long paymentId = id(key);
		Map<String, Object> providerResponse = paymentProviderService.createPayment(
				provider, code, booking.get("booking_code") == null ? "LM-" + bookingId
						: booking.get("booking_code").toString(),
				amount, providerUserId);
		String qrPayload = providerResponse.get("qrPayload").toString();
		jdbcTemplate.update("""
				UPDATE payment_transactions
				SET qr_code_url = ?, checkout_url = ?, qr_image_url = ?
				WHERE id = ?
				""",
				qrPayload,
				providerResponse.get("checkoutUrl"),
				providerResponse.get("qrImageUrl"),
				paymentId);
		Map<String, Object> result = paymentById(paymentId);
		result.put("qr_payload", qrPayload);
		result.put("checkout_url", providerResponse.get("checkoutUrl"));
		result.put("qr_image_url", providerResponse.get("qrImageUrl"));
		return result;
	}

	@Transactional
	public Map<String, Object> paymentStatus(long userId, long paymentId) {
		Map<String, Object> payment = customerBookingPayment(userId, paymentId);
		if ("PENDING".equals(payment.get("status"))
				&& ("MOMO".equals(payment.get("provider")) || "ZALOPAY".equals(payment.get("provider")))) {
			try {
				var notification = paymentProviderService.queryPaymentStatus(
						payment.get("provider").toString(),
						payment.get("provider_transaction_code").toString());
				if (notification.isPresent()) {
					confirmProviderPayment(notification.get());
					return customerBookingPayment(userId, paymentId);
				}
			} catch (RuntimeException ignored) {
				// Keep PENDING so polling continues if the payment query endpoint is temporarily unreachable.
			}
		}
		return payment;
	}

	private Map<String, Object> activeShift(long staffUserId) {
		List<Map<String, Object>> shifts = jdbcTemplate.queryForList("""
				SELECT id, cinema_id FROM staff_shifts
				WHERE staff_user_id = ? AND status = 'IN_PROGRESS'
				FOR UPDATE
				""", staffUserId);
		if (shifts.isEmpty()) {
			throw new ApiException(HttpStatus.CONFLICT, "Bạn chưa bắt đầu ca làm");
		}
		if (shifts.size() > 1) {
			throw new ApiException(HttpStatus.CONFLICT, "Bạn có nhiều ca làm đang mở; vui lòng liên hệ quản trị viên");
		}
		return shifts.getFirst();
	}

	private Map<String, Object> counterSale(long staffUserId, long bookingId, boolean lock) {
		String sql = """
				SELECT b.id, b.booking_code, b.status, b.total_amount_vnd, b.expires_at,
					b.buyer_name, b.buyer_phone, b.sold_by_staff_user_id,
					c.id AS cinema_id
				FROM bookings b
				JOIN showtimes st ON st.id = b.showtime_id
				JOIN auditoriums a ON a.id = st.auditorium_id
				JOIN cinemas c ON c.id = a.cinema_id
				WHERE b.id = ? AND b.sales_channel = 'COUNTER' AND b.sold_by_staff_user_id = ?
				""" + (lock ? " FOR UPDATE" : "");
		List<Map<String, Object>> sales = jdbcTemplate.queryForList(sql, bookingId, staffUserId);
		if (sales.isEmpty()) {
			throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn bán vé tại quầy");
		}
		return sales.getFirst();
	}

	private Map<String, Object> staffSalePayment(long staffUserId, long bookingId, long paymentId) {
		List<Map<String, Object>> payments = jdbcTemplate.queryForList("""
				SELECT pt.id, pt.booking_id, pt.provider, pt.provider_transaction_code,
					pt.amount_vnd, pt.status, pt.qr_code_url, pt.qr_code_url AS qr_payload,
					pt.checkout_url, pt.qr_image_url, pt.created_at
				FROM payment_transactions pt
				JOIN bookings b ON b.id = pt.booking_id
				WHERE pt.id = ? AND pt.booking_id = ? AND b.sales_channel = 'COUNTER'
					AND b.sold_by_staff_user_id = ? AND pt.transaction_type = 'PAYMENT'
				""", paymentId, bookingId, staffUserId);
		if (payments.isEmpty()) {
			throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy giao dịch của đơn bán vé");
		}
		return payments.getFirst();
	}

	private Map<String, Object> counterSaleDetails(Map<String, Object> sale) {
		long bookingId = ((Number) sale.get("id")).longValue();
		List<Map<String, Object>> issuedTickets = jdbcTemplate.queryForList("""
				SELECT t.id AS ticket_id, t.ticket_code, t.status AS ticket_status, s.seat_code
				FROM tickets t
				JOIN booking_seats bs ON bs.id = t.booking_seat_id
				JOIN showtime_seats ss ON ss.id = bs.showtime_seat_id
				JOIN seats s ON s.id = ss.seat_id
				WHERE bs.booking_id = ?
				ORDER BY s.seat_row, s.seat_number
				""", bookingId);
		Map<String, Object> result = new LinkedHashMap<>();
		result.put("bookingId", bookingId);
		result.put("bookingCode", sale.get("booking_code"));
		result.put("status", sale.get("status"));
		result.put("totalAmountVnd", sale.get("total_amount_vnd"));
		result.put("buyerName", sale.get("buyer_name"));
		result.put("buyerPhone", sale.get("buyer_phone"));
		result.put("tickets", issuedTickets);
		return result;
	}

	private void ensureSaleAtActiveShift(long staffUserId, Map<String, Object> sale) {
		Map<String, Object> shift = activeShift(staffUserId);
		if (((Number) shift.get("cinema_id")).longValue()
				!= ((Number) sale.get("cinema_id")).longValue()) {
			throw forbidden("Đơn bán vé không thuộc rạp đang mở ca");
		}
	}

	private static String paymentProvider(String requestedProvider) {
		String provider = requestedProvider.trim().toUpperCase(Locale.ROOT);
		if (!Set.of("MOMO", "ZALOPAY", "SEPAY").contains(provider)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Phương thức thanh toán không hợp lệ");
		}
		return provider;
	}

	private void ensurePendingBooking(Map<String, Object> booking) {
		if (!"PENDING".equals(booking.get("status"))
				|| booking.get("expires_at") == null
				|| !localTime(booking.get("expires_at")).isAfter(now())) {
			throw new ApiException(HttpStatus.CONFLICT, "Đơn đặt vé đã hết hạn hoặc không thể thanh toán");
		}
	}

	private Map<String, Object> customerBookingPayment(long userId, long paymentId) {
		return one("""
				SELECT pt.id, pt.booking_id, pt.provider, pt.provider_transaction_code,
					pt.amount_vnd, pt.status, pt.qr_code_url, pt.qr_code_url AS qr_payload,
					pt.checkout_url, pt.qr_image_url, pt.created_at
				FROM payment_transactions pt
				JOIN bookings b ON b.id = pt.booking_id
				WHERE pt.id = ? AND b.user_id = ? AND pt.transaction_type = 'PAYMENT'
				""", paymentId, userId, "Không tìm thấy giao dịch");
	}

	@Transactional
	public Map<String, Object> confirmProviderPayment(PaymentProviderService.ProviderNotification notification) {
		Map<String, Object> paymentReference = one("""
				SELECT id, booking_id
				FROM payment_transactions
				WHERE provider = ? AND provider_transaction_code = ? AND transaction_type = 'PAYMENT'
				""", notification.provider(), notification.orderId(), "Không tìm thấy giao dịch thanh toán");
		Object bookingId = paymentReference.get("booking_id");
		if (bookingId == null) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Giao dịch không thuộc đơn đặt vé");
		}
		Map<String, Object> booking = one("""
				SELECT id, status, expires_at, sales_channel FROM bookings WHERE id = ? FOR UPDATE
				""", bookingId, "Không tìm thấy đơn đặt vé");
		Map<String, Object> payment = one("""
				SELECT id, booking_id, provider, provider_transaction_code, amount_vnd, status
				FROM payment_transactions
				WHERE id = ? AND transaction_type = 'PAYMENT'
				FOR UPDATE
				""", paymentReference.get("id"), "Không tìm thấy giao dịch thanh toán");
		if (!notification.provider().equals(payment.get("provider"))
				|| !notification.orderId().equals(payment.get("provider_transaction_code"))) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Thông báo không khớp giao dịch thanh toán");
		}
		if (((Number) payment.get("amount_vnd")).longValue() != notification.amount()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Số tiền thông báo không khớp giao dịch");
		}
		if ("SUCCESS".equals(payment.get("status"))) {
			return paymentById(((Number) payment.get("id")).longValue());
		}
		if (!"PENDING".equals(payment.get("status"))) {
			return paymentById(((Number) payment.get("id")).longValue());
		}
		if (!notification.successful()) {
			jdbcTemplate.update("UPDATE payment_transactions SET status = 'FAILED' WHERE id = ?", payment.get("id"));
			return paymentById(((Number) payment.get("id")).longValue());
		}

		if (!"PENDING".equals(booking.get("status"))
				|| booking.get("expires_at") == null
				|| !localTime(booking.get("expires_at")).isAfter(now())) {
			jdbcTemplate.update("UPDATE payment_transactions SET status = 'CANCELLED' WHERE id = ?", payment.get("id"));
			expireBookingAndReleaseSeats(((Number) booking.get("id")).longValue());
			return paymentById(((Number) payment.get("id")).longValue());
		}
		if ("COUNTER".equals(booking.get("sales_channel"))
				&& !counterSaleSeatsHeld(((Number) booking.get("id")).longValue())) {
			jdbcTemplate.update("UPDATE payment_transactions SET status = 'CANCELLED' WHERE id = ?", payment.get("id"));
			expireBookingAndReleaseSeats(((Number) booking.get("id")).longValue());
			return paymentById(((Number) payment.get("id")).longValue());
		}

		jdbcTemplate.update("UPDATE payment_transactions SET status = 'SUCCESS' WHERE id = ?", payment.get("id"));
		issueBookingTickets(((Number) booking.get("id")).longValue());
		return paymentById(((Number) payment.get("id")).longValue());
	}

	@Transactional
	public Map<String, Object> simulatePayment(long userId, long paymentId, boolean success) {
		if (!paymentSimulationEnabled) {
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
					"Mô phỏng thanh toán đã bị tắt trong môi trường này");
		}
		Map<String, Object> payment = one("""
				SELECT id, booking_id, amount_vnd, status, transaction_type, provider
				FROM payment_transactions WHERE id = ? FOR UPDATE
				""", paymentId, "Không tìm thấy giao dịch");
		if (!"PENDING".equals(payment.get("status")) || !"PAYMENT".equals(payment.get("transaction_type"))) {
			throw new ApiException(HttpStatus.CONFLICT, "Giao dịch này đã được xử lý");
		}
		if (!"OTHER".equals(payment.get("provider"))) {
			throw new ApiException(HttpStatus.CONFLICT, "Không thể mô phỏng giao dịch của cổng thanh toán");
		}
		Object bookingId = payment.get("booking_id");
		if (bookingId == null) {
			throw new ApiException(HttpStatus.CONFLICT, "Chỉ hỗ trợ thanh toán đơn đặt vé");
		}
		Map<String, Object> booking = one("""
				SELECT id, status, expires_at, user_id
				FROM bookings WHERE id = ? FOR UPDATE
				""", bookingId, "Không tìm thấy đơn đặt vé");
		if (((Number) booking.get("user_id")).longValue() != userId) {
			throw forbidden("Bạn không có quyền thanh toán đơn này");
		}
		if (!"PENDING".equals(booking.get("status"))
				|| booking.get("expires_at") == null
				|| !localTime(booking.get("expires_at")).isAfter(now())) {
			jdbcTemplate.update("UPDATE payment_transactions SET status = 'CANCELLED' WHERE id = ?", paymentId);
			expireBookingAndReleaseSeats(((Number) bookingId).longValue());
			return paymentById(paymentId);
		}
		if (!success) {
			jdbcTemplate.update("UPDATE payment_transactions SET status = 'FAILED' WHERE id = ?", paymentId);
			return paymentById(paymentId);
		}
		jdbcTemplate.update("UPDATE payment_transactions SET status = 'SUCCESS' WHERE id = ?", paymentId);
		issueBookingTickets(((Number) bookingId).longValue());
		return paymentById(paymentId);
	}

	public List<Map<String, Object>> searchTickets(long staffUserId, String query) {
		String value = query == null ? "" : query.trim();
		if (value.isEmpty()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Vui lòng nhập mã vé, mã đặt chỗ hoặc số điện thoại");
		}
		List<Long> cinemaIds = jdbcTemplate.queryForList("""
				SELECT cinema_id FROM staff_shifts
				WHERE staff_user_id = ? AND status = 'IN_PROGRESS'
				""", Long.class, staffUserId);
		if (cinemaIds.isEmpty()) {
			throw new ApiException(HttpStatus.CONFLICT, "Bạn chưa bắt đầu ca làm");
		}
		String phone = normalizePhone(value);
		return jdbcTemplate.queryForList("""
				SELECT t.id AS ticket_id, t.ticket_code, t.status AS ticket_status, b.booking_code,
					COALESCE(u.full_name, b.buyer_name) AS owner_name,
					COALESCE(u.phone, b.buyer_phone) AS owner_phone, m.title AS movie_title,
					st.starts_at, c.name AS cinema_name, a.name AS auditorium_name, s.seat_code
				FROM tickets t
				JOIN booking_seats bs ON bs.id = t.booking_seat_id
				JOIN showtime_seats ss ON ss.id = bs.showtime_seat_id
				JOIN showtimes st ON st.id = ss.showtime_id
				JOIN movies m ON m.id = st.movie_id
				JOIN bookings b ON b.id = bs.booking_id
				JOIN auditoriums a ON a.id = st.auditorium_id
				JOIN cinemas c ON c.id = a.cinema_id
				JOIN seats s ON s.id = ss.seat_id
				LEFT JOIN users u ON u.id = t.current_owner_id
				WHERE c.id = ? AND (t.ticket_code = ? OR b.booking_code = ?
					OR COALESCE(u.phone, b.buyer_phone) = ?
					OR COALESCE(u.phone, b.buyer_phone) = ?)
				ORDER BY st.starts_at, s.seat_row, s.seat_number
				""", cinemaIds.getFirst(), value, value, value, phone);
	}

	private static String normalizePhone(String value) {
		String digits = value.replaceAll("\\D", "");
		if (digits.length() == 9) {
			return "0" + digits;
		}
		if (digits.startsWith("84") && digits.length() == 11) {
			return "0" + digits.substring(2);
		}
		return digits;
	}

	@Transactional
	public Map<String, Object> checkIn(long staffUserId, String ticketCode) {
		if (jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM staff_profiles WHERE user_id = ?", Integer.class, staffUserId) == 0) {
			throw forbidden("Tài khoản chưa được thiết lập hồ sơ nhân viên");
		}
		List<Long> cinemaIds = jdbcTemplate.queryForList("""
				SELECT cinema_id FROM staff_shifts
				WHERE staff_user_id = ? AND status = 'IN_PROGRESS'
				""", Long.class, staffUserId);
		if (cinemaIds.isEmpty()) {
			throw new ApiException(HttpStatus.CONFLICT, "Bạn chưa bắt đầu ca làm");
		}
		Map<String, Object> ticket = one("""
				SELECT t.id, t.status, st.starts_at, st.ends_at, c.id AS cinema_id
				FROM tickets t
				JOIN booking_seats bs ON bs.id = t.booking_seat_id
				JOIN showtime_seats ss ON ss.id = bs.showtime_seat_id
				JOIN showtimes st ON st.id = ss.showtime_id
				JOIN auditoriums a ON a.id = st.auditorium_id
				JOIN cinemas c ON c.id = a.cinema_id
				WHERE t.ticket_code = ? FOR UPDATE
				""", ticketCode.trim(), "Không tìm thấy vé");
		if (((Number) ticket.get("cinema_id")).longValue() != cinemaIds.getFirst()) {
			throw new ApiException(HttpStatus.FORBIDDEN, "Vé không thuộc rạp đang mở ca");
		}
		if (!"BOOKED".equals(ticket.get("status"))) {
			throw new ApiException(HttpStatus.CONFLICT, "Vé đã được sử dụng hoặc không hợp lệ");
		}
		LocalDateTime startsAt = localTime(ticket.get("starts_at"));
		LocalDateTime endsAt = localTime(ticket.get("ends_at"));
		if (now().isBefore(startsAt.minusMinutes(30)) || now().isAfter(endsAt)) {
			throw new ApiException(HttpStatus.CONFLICT, "Vé chưa đến thời gian check-in hoặc suất chiếu đã kết thúc");
		}
		long ticketId = ((Number) ticket.get("id")).longValue();
		jdbcTemplate.update("UPDATE tickets SET status = 'CHECKED_IN' WHERE id = ?", ticketId);
		jdbcTemplate.update("""
				INSERT INTO ticket_checkins (ticket_id, staff_user_id, checked_in_at)
				VALUES (?, ?, UTC_TIMESTAMP())
				""", ticketId, staffUserId);
		return Map.of("ticketId", ticketId, "ticketCode", ticketCode.trim(),
				"status", "CHECKED_IN", "checkedInAt", now());
	}

	@Transactional
	public Map<String, Object> startShift(long staffUserId, long cinemaId) {
		Map<String, Object> profile = one("""
				SELECT staff_code, cinema_id
				FROM staff_profiles
				WHERE user_id = ?
				FOR UPDATE
				""", staffUserId, "Tài khoản chưa được thiết lập hồ sơ nhân viên");
		if (profile.get("cinema_id") != null
				&& ((Number) profile.get("cinema_id")).longValue() != cinemaId) {
			throw new ApiException(HttpStatus.FORBIDDEN,
					"Nhân viên không được bắt đầu ca tại rạp này");
		}
		if (jdbcTemplate.queryForList("""
				SELECT id FROM cinemas
				WHERE id = ? AND status = 'ACTIVE'
				FOR UPDATE
				""", cinemaId).isEmpty()) {
			throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy rạp đang hoạt động");
		}
		if (jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM staff_shifts
				WHERE staff_user_id = ? AND status = 'IN_PROGRESS'
				""", Integer.class, staffUserId) > 0) {
			throw new ApiException(HttpStatus.CONFLICT, "Nhân viên đang có ca làm chưa kết thúc");
		}
		KeyHolder key = new GeneratedKeyHolder();
		jdbcTemplate.update(connection -> {
			var statement = connection.prepareStatement("""
					INSERT INTO staff_shifts (staff_user_id, cinema_id, started_at, status)
					VALUES (?, ?, UTC_TIMESTAMP(), 'IN_PROGRESS')
					""", java.sql.Statement.RETURN_GENERATED_KEYS);
			statement.setLong(1, staffUserId);
			statement.setLong(2, cinemaId);
			return statement;
		}, key);
		return one("SELECT id, staff_user_id, cinema_id, started_at, ended_at, status FROM staff_shifts WHERE id = ?",
				id(key), "Không tìm thấy ca làm");
	}

	public Map<String, Object> currentShift(long staffUserId) {
		List<Map<String, Object>> shifts = jdbcTemplate.queryForList("""
				SELECT id, staff_user_id, cinema_id, started_at, ended_at, status
				FROM staff_shifts
				WHERE staff_user_id = ? AND status = 'IN_PROGRESS'
				ORDER BY id DESC
				""", staffUserId);
		return shifts.isEmpty() ? null : shifts.getFirst();
	}

	public List<Map<String, Object>> activeCinemas() {
		return jdbcTemplate.queryForList("""
				SELECT id, name FROM cinemas
				WHERE status = 'ACTIVE'
				ORDER BY name
				""");
	}

	@Transactional
	public Map<String, Object> endShift(long staffUserId) {
		List<Long> shiftIds = jdbcTemplate.queryForList("""
				SELECT id FROM staff_shifts
				WHERE staff_user_id = ? AND status = 'IN_PROGRESS'
				FOR UPDATE
				""", Long.class, staffUserId);
		if (shiftIds.isEmpty()) {
			throw new ApiException(HttpStatus.CONFLICT, "Nhân viên không có ca làm đang mở");
		}
		long shiftId = shiftIds.getFirst();
		jdbcTemplate.update("""
				UPDATE staff_shifts
				SET status = 'COMPLETED', ended_at = UTC_TIMESTAMP()
				WHERE id = ?
				""", shiftId);
		return one("SELECT id, staff_user_id, cinema_id, started_at, ended_at, status FROM staff_shifts WHERE id = ?",
				shiftId, "Không tìm thấy ca làm");
	}

	@Transactional
	public void expireHolds() {
		jdbcTemplate.update("""
				UPDATE bookings SET status = 'EXPIRED', expires_at = NULL
				WHERE status = 'PENDING' AND expires_at <= UTC_TIMESTAMP()
				""");
		jdbcTemplate.update("""
				UPDATE payment_transactions
				SET status = 'CANCELLED'
				WHERE status = 'PENDING'
					AND booking_id IN (SELECT id FROM bookings WHERE status = 'EXPIRED')
				""");
		jdbcTemplate.update("""
				UPDATE showtime_seats
				SET status = 'AVAILABLE', active_booking_id = NULL, hold_expires_at = NULL
				WHERE status = 'HELD'
					AND active_booking_id IN (SELECT id FROM bookings WHERE status = 'EXPIRED')
				""");
	}

	private Map<String, Object> paymentById(long paymentId) {
		return one("""
				SELECT id, booking_id, provider, transaction_type,
					provider_transaction_code, amount_vnd, status, qr_code_url,
					qr_code_url AS qr_payload,
					checkout_url, qr_image_url, created_at
				FROM payment_transactions WHERE id = ?
				""", paymentId, "Không tìm thấy giao dịch");
	}

	private void issueBookingTickets(long bookingId) {
		jdbcTemplate.update("UPDATE bookings SET status = 'BOOKED', expires_at = NULL WHERE id = ?", bookingId);
		jdbcTemplate.update("""
				UPDATE showtime_seats SET status = 'BOOKED', hold_expires_at = NULL
				WHERE active_booking_id = ? AND status = 'HELD'
				""", bookingId);
		List<Long> bookingSeatIds = jdbcTemplate.queryForList(
				"SELECT id FROM booking_seats WHERE booking_id = ?", Long.class, bookingId);
		for (Long bookingSeatId : bookingSeatIds) {
			jdbcTemplate.update("""
					INSERT INTO tickets (ticket_code, booking_seat_id, current_owner_id)
					SELECT ?, bs.id, b.user_id
					FROM booking_seats bs JOIN bookings b ON b.id = bs.booking_id
					WHERE bs.id = ?
					""", newTicketCode(), bookingSeatId);
		}
	}

	private void expireBookingAndReleaseSeats(long bookingId) {
		jdbcTemplate.update("""
				UPDATE bookings SET status = 'EXPIRED', expires_at = NULL
				WHERE id = ? AND status = 'PENDING'
				""", bookingId);
		jdbcTemplate.update("""
				UPDATE showtime_seats
				SET status = 'AVAILABLE', active_booking_id = NULL, hold_expires_at = NULL
				WHERE active_booking_id = ? AND status = 'HELD'
				""", bookingId);
	}

	private Map<String, Object> one(String sql, Object argument, String notFoundMessage) {
		List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, argument);
		if (rows.isEmpty()) {
			throw new ApiException(HttpStatus.NOT_FOUND, notFoundMessage);
		}
		return rows.getFirst();
	}

	private Map<String, Object> one(String sql, Object first, Object second, String notFoundMessage) {
		List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, first, second);
		if (rows.isEmpty()) {
			throw new ApiException(HttpStatus.NOT_FOUND, notFoundMessage);
		}
		return rows.getFirst();
	}

	private static long id(KeyHolder holder) {
		Number id = holder.getKey();
		if (id == null) {
			throw new IllegalStateException("Không thể tạo mã dữ liệu");
		}
		return id.longValue();
	}

	private static String newTicketCode() {
		byte[] random = new byte[10];
		RANDOM.nextBytes(random);
		return "TK-" + java.util.HexFormat.of().withUpperCase().formatHex(random);
	}

	private static LocalDateTime localTime(Object value) {
		if (value instanceof java.sql.Timestamp timestamp) {
			return timestamp.toLocalDateTime();
		}
		if (value instanceof LocalDateTime dateTime) {
			return dateTime;
		}
		throw new IllegalStateException("Không thể đọc thời gian từ cơ sở dữ liệu");
	}

	private static LocalDateTime now() {
		return LocalDateTime.now(ZoneOffset.UTC);
	}

	private static ApiException forbidden(String message) {
		return new ApiException(HttpStatus.FORBIDDEN, message);
	}
}
