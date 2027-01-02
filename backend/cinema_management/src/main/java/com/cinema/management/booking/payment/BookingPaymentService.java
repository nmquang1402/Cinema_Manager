package com.cinema.management.booking.payment;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.cinema.management.booking.counter.CounterSaleQuery;
import com.cinema.management.booking.expiry.BookingExpiryService;
import com.cinema.management.booking.payment.provider.PaymentProviderService;
import com.cinema.management.booking.support.BookingSupport;
import com.cinema.management.booking.ticket.TicketIssuer;
import com.cinema.management.common.ApiException;

@Service
public class BookingPaymentService {

	private final JdbcTemplate jdbcTemplate;
	private final PaymentProviderService paymentProviderService;
	private final CounterSaleQuery counterSaleQuery;
	private final BookingExpiryService bookingExpiryService;
	private final TicketIssuer ticketIssuer;
	private final boolean paymentSimulationEnabled;

	public BookingPaymentService(
			JdbcTemplate jdbcTemplate,
			PaymentProviderService paymentProviderService,
			CounterSaleQuery counterSaleQuery,
			BookingExpiryService bookingExpiryService,
			TicketIssuer ticketIssuer,
			@Value("${app.payment.simulation-enabled:true}") boolean paymentSimulationEnabled) {
		this.jdbcTemplate = jdbcTemplate;
		this.paymentProviderService = paymentProviderService;
		this.counterSaleQuery = counterSaleQuery;
		this.bookingExpiryService = bookingExpiryService;
		this.ticketIssuer = ticketIssuer;
		this.paymentSimulationEnabled = paymentSimulationEnabled;
	}

	@Transactional
	public Map<String, Object> createBookingPayment(long userId, long bookingId, String requestedProvider) {
		String provider = paymentProvider(requestedProvider);
		Map<String, Object> booking = BookingSupport.one(jdbcTemplate, """
				SELECT id, booking_code, status, total_amount_vnd, expires_at
				FROM bookings WHERE id = ? AND user_id = ? FOR UPDATE
				""", bookingId, userId, "Không tìm thấy đơn đặt vé");
		BookingSupport.ensurePendingBooking(booking);
		return createProviderPayment(booking, provider, userId);
	}

	@Transactional
	public Map<String, Object> createCounterSalePayment(long staffUserId, long bookingId, String requestedProvider) {
		String provider = paymentProvider(requestedProvider);
		Map<String, Object> sale = counterSaleQuery.counterSale(staffUserId, bookingId, true);
		counterSaleQuery.ensureSaleAtActiveShift(staffUserId, sale);
		BookingSupport.ensurePendingBooking(sale);
		counterSaleQuery.ensureCounterSaleSeatsHeld(bookingId);
		return createProviderPayment(sale, provider, staffUserId);
	}

	@Transactional
	public Map<String, Object> counterSalePaymentStatus(long staffUserId, long bookingId, long paymentId) {
		counterSaleQuery.counterSale(staffUserId, bookingId, false);
		Map<String, Object> payment = counterSaleQuery.staffSalePayment(staffUserId, bookingId, paymentId);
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
		return counterSaleQuery.staffSalePayment(staffUserId, bookingId, paymentId);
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

	@Transactional
	public Map<String, Object> confirmProviderPayment(PaymentProviderService.ProviderNotification notification) {
		Map<String, Object> paymentReference = BookingSupport.one(jdbcTemplate, """
				SELECT id, booking_id
				FROM payment_transactions
				WHERE provider = ? AND provider_transaction_code = ? AND transaction_type = 'PAYMENT'
				""", notification.provider(), notification.orderId(), "Không tìm thấy giao dịch thanh toán");
		Object bookingId = paymentReference.get("booking_id");
		if (bookingId == null) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Giao dịch không thuộc đơn đặt vé");
		}
		Map<String, Object> booking = BookingSupport.one(jdbcTemplate, """
				SELECT id, status, expires_at, sales_channel FROM bookings WHERE id = ? FOR UPDATE
				""", bookingId, "Không tìm thấy đơn đặt vé");
		Map<String, Object> payment = BookingSupport.one(jdbcTemplate, """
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
				|| !BookingSupport.localTime(booking.get("expires_at")).isAfter(BookingSupport.now())) {
			jdbcTemplate.update("UPDATE payment_transactions SET status = 'CANCELLED' WHERE id = ?", payment.get("id"));
			bookingExpiryService.expireBookingAndReleaseSeats(((Number) booking.get("id")).longValue());
			return paymentById(((Number) payment.get("id")).longValue());
		}
		if ("COUNTER".equals(booking.get("sales_channel"))
				&& !counterSaleQuery.counterSaleSeatsHeld(((Number) booking.get("id")).longValue())) {
			jdbcTemplate.update("UPDATE payment_transactions SET status = 'CANCELLED' WHERE id = ?", payment.get("id"));
			bookingExpiryService.expireBookingAndReleaseSeats(((Number) booking.get("id")).longValue());
			return paymentById(((Number) payment.get("id")).longValue());
		}

		jdbcTemplate.update("UPDATE payment_transactions SET status = 'SUCCESS' WHERE id = ?", payment.get("id"));
		ticketIssuer.issueBookingTickets(((Number) booking.get("id")).longValue());
		return paymentById(((Number) payment.get("id")).longValue());
	}

	@Transactional
	public Map<String, Object> simulatePayment(long userId, long paymentId, boolean success) {
		if (!paymentSimulationEnabled) {
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
					"Mô phỏng thanh toán đã bị tắt trong môi trường này");
		}
		Map<String, Object> payment = BookingSupport.one(jdbcTemplate, """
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
		Map<String, Object> booking = BookingSupport.one(jdbcTemplate, """
				SELECT id, status, expires_at, user_id
				FROM bookings WHERE id = ? FOR UPDATE
				""", bookingId, "Không tìm thấy đơn đặt vé");
		if (((Number) booking.get("user_id")).longValue() != userId) {
			throw BookingSupport.forbidden("Bạn không có quyền thanh toán đơn này");
		}
		if (!"PENDING".equals(booking.get("status"))
				|| booking.get("expires_at") == null
				|| !BookingSupport.localTime(booking.get("expires_at")).isAfter(BookingSupport.now())) {
			jdbcTemplate.update("UPDATE payment_transactions SET status = 'CANCELLED' WHERE id = ?", paymentId);
			bookingExpiryService.expireBookingAndReleaseSeats(((Number) bookingId).longValue());
			return paymentById(paymentId);
		}
		if (!success) {
			jdbcTemplate.update("UPDATE payment_transactions SET status = 'FAILED' WHERE id = ?", paymentId);
			return paymentById(paymentId);
		}
		jdbcTemplate.update("UPDATE payment_transactions SET status = 'SUCCESS' WHERE id = ?", paymentId);
		ticketIssuer.issueBookingTickets(((Number) bookingId).longValue());
		return paymentById(paymentId);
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
		long paymentId = BookingSupport.id(key);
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

	private static String paymentProvider(String requestedProvider) {
		String provider = requestedProvider.trim().toUpperCase(Locale.ROOT);
		if (!Set.of("ZALOPAY", "SEPAY").contains(provider)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Phương thức thanh toán không hợp lệ");
		}
		return provider;
	}

	private Map<String, Object> customerBookingPayment(long userId, long paymentId) {
		return BookingSupport.one(jdbcTemplate, """
				SELECT pt.id, pt.booking_id, pt.provider, pt.provider_transaction_code,
					pt.amount_vnd, pt.status, pt.qr_code_url, pt.qr_code_url AS qr_payload,
					pt.checkout_url, pt.qr_image_url, pt.created_at
				FROM payment_transactions pt
				JOIN bookings b ON b.id = pt.booking_id
				WHERE pt.id = ? AND b.user_id = ? AND pt.transaction_type = 'PAYMENT'
				""", paymentId, userId, "Không tìm thấy giao dịch");
	}

	private Map<String, Object> paymentById(long paymentId) {
		return BookingSupport.one(jdbcTemplate, """
				SELECT id, booking_id, provider, transaction_type,
					provider_transaction_code, amount_vnd, status, qr_code_url,
					qr_code_url AS qr_payload,
					checkout_url, qr_image_url, created_at
				FROM payment_transactions WHERE id = ?
				""", paymentId, "Không tìm thấy giao dịch");
	}
}
