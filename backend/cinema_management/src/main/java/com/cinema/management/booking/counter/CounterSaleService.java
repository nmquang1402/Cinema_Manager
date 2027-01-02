package com.cinema.management.booking.counter;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.cinema.management.booking.shift.ShiftService;
import com.cinema.management.booking.support.BookingSupport;
import com.cinema.management.booking.support.SeatHoldService;
import com.cinema.management.booking.ticket.TicketIssuer;
import com.cinema.management.common.ApiException;
import com.cinema.management.common.CinemaDtos.CounterSaleRequest;

@Service
public class CounterSaleService {

	private final JdbcTemplate jdbcTemplate;
	private final CounterSaleQuery counterSaleQuery;
	private final ShiftService shiftService;
	private final SeatHoldService seatHoldService;
	private final TicketIssuer ticketIssuer;

	public CounterSaleService(
			JdbcTemplate jdbcTemplate,
			CounterSaleQuery counterSaleQuery,
			ShiftService shiftService,
			SeatHoldService seatHoldService,
			TicketIssuer ticketIssuer) {
		this.jdbcTemplate = jdbcTemplate;
		this.counterSaleQuery = counterSaleQuery;
		this.shiftService = shiftService;
		this.seatHoldService = seatHoldService;
		this.ticketIssuer = ticketIssuer;
	}

	@Transactional
	public Map<String, Object> createCounterSale(long staffUserId, CounterSaleRequest request) {
		seatHoldService.ensureUniqueSeatIds(request.seatIds());
		Map<String, Object> shift = shiftService.activeShift(staffUserId);
		Map<String, Object> showtime = seatHoldService.lockShowtime(request.showtimeId());
		if (((Number) showtime.get("cinema_id")).longValue()
				!= ((Number) shift.get("cinema_id")).longValue()) {
			throw BookingSupport.forbidden("Suất chiếu không thuộc rạp đang mở ca");
		}
		if (!"SCHEDULED".equals(showtime.get("status"))
				|| !"ACTIVE".equals(showtime.get("auditorium_status"))
				|| !"ACTIVE".equals(showtime.get("cinema_status"))
				|| !BookingSupport.localTime(showtime.get("starts_at")).isAfter(BookingSupport.now())) {
			throw new ApiException(HttpStatus.CONFLICT, "Suất chiếu không còn nhận đặt vé");
		}

		List<Map<String, Object>> seats = seatHoldService.lockSeatsForShowtime(
				request.showtimeId(), request.seatIds());
		SeatHoldService.SeatPricing pricing = seatHoldService.priceSeats(seats, showtime);

		LocalDateTime expiresAt = BookingSupport.now().plusMinutes(10);
		String bookingCode = "LM-" + UUID.randomUUID().toString().replace("-", "")
				.substring(0, 12).toUpperCase(Locale.ROOT);
		KeyHolder key = new GeneratedKeyHolder();
		long totalAmount = pricing.totalAmount();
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
			statement.setLong(6, totalAmount);
			statement.setObject(7, expiresAt);
			return statement;
		}, key);
		long bookingId = BookingSupport.id(key);

		seatHoldService.holdSeats(bookingId, request.showtimeId(), seats, pricing.seatPrices(), expiresAt);
		return Map.of(
				"bookingId", bookingId,
				"bookingCode", bookingCode,
				"status", "PENDING",
				"totalAmountVnd", totalAmount,
				"expiresAt", expiresAt);
	}

	@Transactional
	public Map<String, Object> confirmCounterSaleCash(long staffUserId, long bookingId) {
		Map<String, Object> sale = counterSaleQuery.counterSale(staffUserId, bookingId, true);
		counterSaleQuery.ensureSaleAtActiveShift(staffUserId, sale);
		if ("BOOKED".equals(sale.get("status"))) {
			if (jdbcTemplate.queryForObject("""
					SELECT COUNT(*) FROM payment_transactions
					WHERE booking_id = ? AND provider = 'OTHER'
						AND transaction_type = 'PAYMENT' AND status = 'SUCCESS'
					""", Integer.class, bookingId) == 0) {
				throw new ApiException(HttpStatus.CONFLICT, "Đơn đã được thanh toán bằng phương thức khác");
			}
			return counterSaleQuery.counterSaleDetails(sale);
		}
		BookingSupport.ensurePendingBooking(sale);
		counterSaleQuery.ensureCounterSaleSeatsHeld(bookingId);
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
		ticketIssuer.issueBookingTickets(bookingId);
		Map<String, Object> bookedSale = new LinkedHashMap<>(sale);
		bookedSale.put("status", "BOOKED");
		return counterSaleQuery.counterSaleDetails(bookedSale);
	}
}
