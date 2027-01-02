package com.cinema.management.booking.counter;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.cinema.management.booking.shift.ShiftService;
import com.cinema.management.booking.support.BookingSupport;
import com.cinema.management.common.ApiException;

@Service
public class CounterSaleQuery {

	private final JdbcTemplate jdbcTemplate;
	private final ShiftService shiftService;

	public CounterSaleQuery(JdbcTemplate jdbcTemplate, ShiftService shiftService) {
		this.jdbcTemplate = jdbcTemplate;
		this.shiftService = shiftService;
	}

	public Map<String, Object> counterSale(long staffUserId, long bookingId, boolean lock) {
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

	public Map<String, Object> staffSalePayment(long staffUserId, long bookingId, long paymentId) {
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

	public Map<String, Object> counterSaleDetails(Map<String, Object> sale) {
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

	public void ensureSaleAtActiveShift(long staffUserId, Map<String, Object> sale) {
		Map<String, Object> shift = shiftService.activeShift(staffUserId);
		if (((Number) shift.get("cinema_id")).longValue()
				!= ((Number) sale.get("cinema_id")).longValue()) {
			throw BookingSupport.forbidden("Đơn bán vé không thuộc rạp đang mở ca");
		}
	}

	public boolean counterSaleSeatsHeld(long bookingId) {
		Integer totalSeats = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM booking_seats WHERE booking_id = ?", Integer.class, bookingId);
		Integer heldSeats = jdbcTemplate.queryForObject("""
				SELECT COUNT(*)
				FROM booking_seats bs
				JOIN showtime_seats ss ON ss.id = bs.showtime_seat_id
				WHERE bs.booking_id = ? AND ss.status = 'HELD'
					AND ss.active_booking_id = bs.booking_id AND ss.hold_expires_at > ?
				""", Integer.class, bookingId, BookingSupport.now());
		return totalSeats != null && heldSeats != null && totalSeats > 0 && totalSeats.equals(heldSeats);
	}

	public void ensureCounterSaleSeatsHeld(long bookingId) {
		if (!counterSaleSeatsHeld(bookingId)) {
			throw new ApiException(HttpStatus.CONFLICT, "Ghế của đơn bán vé không còn được giữ");
		}
	}
}
