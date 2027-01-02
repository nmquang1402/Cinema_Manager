package com.cinema.management.booking.schema;

import java.util.List;
import java.util.Locale;

import jakarta.annotation.PostConstruct;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class BookingSchemaInitializer {

	private final JdbcTemplate jdbcTemplate;

	public BookingSchemaInitializer(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@PostConstruct
	void initializeSchema() {
		ensurePaymentUrlColumns();
		ensureBookingColumns();
	}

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
}
