package com.cinema.management.admin.report;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.cinema.management.common.ApiException;

@Service
public class RevenueReportService {

	private final JdbcTemplate jdbcTemplate;

	public RevenueReportService(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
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
}
