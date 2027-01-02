package com.cinema.management.booking.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class BookingSchemaInitializerTest {

	private JdbcTemplate jdbcTemplate;
	private RecordingJdbcTemplate recordingJdbcTemplate;

	@BeforeEach
	void setUp() {
		DriverManagerDataSource dataSource = new DriverManagerDataSource(
				"jdbc:h2:mem:booking_schema_initializer_test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
				"sa", "");
		recordingJdbcTemplate = new RecordingJdbcTemplate(dataSource);
		jdbcTemplate = recordingJdbcTemplate;
		jdbcTemplate.execute("DROP ALL OBJECTS");
	}

	@Test
	void completeSchemaRunsNoAlterAndKeepsData() {
		jdbcTemplate.execute("""
				CREATE TABLE payment_transactions (
					id BIGINT PRIMARY KEY, provider VARCHAR(16) NOT NULL,
					checkout_url VARCHAR(2048), qr_image_url VARCHAR(2048)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE bookings (
					id BIGINT PRIMARY KEY, booking_code VARCHAR(40), user_id BIGINT,
					buyer_name VARCHAR(100), buyer_phone VARCHAR(20),
					sales_channel ENUM('ONLINE', 'COUNTER') NOT NULL DEFAULT 'ONLINE',
					sold_by_staff_user_id BIGINT
				)
				""");
		jdbcTemplate.execute("CREATE TABLE tickets (id BIGINT PRIMARY KEY, current_owner_id BIGINT)");
		jdbcTemplate.update("INSERT INTO payment_transactions (id, provider) VALUES (1, 'MOMO')");
		jdbcTemplate.update("INSERT INTO bookings (id, booking_code, user_id, sales_channel) VALUES (1, 'LM-1', 7, 'COUNTER')");
		jdbcTemplate.update("INSERT INTO tickets (id, current_owner_id) VALUES (1, 7)");
		recordingJdbcTemplate.executedSql.clear();

		new BookingSchemaInitializer(jdbcTemplate).initializeSchema();

		assertEquals(List.of(), recordingJdbcTemplate.executedSql);
		assertEquals("LM-1", jdbcTemplate.queryForObject(
				"SELECT booking_code FROM bookings WHERE id = 1", String.class));
		assertEquals("COUNTER", jdbcTemplate.queryForObject(
				"SELECT sales_channel FROM bookings WHERE id = 1", String.class));
		assertEquals("YES", jdbcTemplate.queryForObject("""
				SELECT IS_NULLABLE FROM information_schema.columns
				WHERE LOWER(table_name) = 'bookings' AND LOWER(column_name) = 'user_id'
				""", String.class));
		assertEquals("YES", jdbcTemplate.queryForObject("""
				SELECT IS_NULLABLE FROM information_schema.columns
				WHERE LOWER(table_name) = 'tickets' AND LOWER(column_name) = 'current_owner_id'
				""", String.class));
	}

	@Test
	void missingColumnsAreAddedInOrderAndExistingDataIsPreserved() {
		jdbcTemplate.execute("CREATE TABLE payment_transactions (id BIGINT PRIMARY KEY, provider VARCHAR(16))");
		jdbcTemplate.execute("""
				CREATE TABLE bookings (
					id BIGINT PRIMARY KEY, booking_code VARCHAR(40), user_id BIGINT NOT NULL
				)
				""");
		jdbcTemplate.execute("CREATE TABLE tickets (id BIGINT PRIMARY KEY, current_owner_id BIGINT NOT NULL)");
		jdbcTemplate.update("INSERT INTO bookings (id, booking_code, user_id) VALUES (1, 'LM-1', 7)");
		jdbcTemplate.update("INSERT INTO tickets (id, current_owner_id) VALUES (1, 7)");
		recordingJdbcTemplate.executedSql.clear();

		new BookingSchemaInitializer(jdbcTemplate).initializeSchema();

		List<String> executed = recordingJdbcTemplate.executedSql;
		assertEquals(8, executed.size(), executed.toString());
		assertEquals(1, countContaining(executed, "ALTER TABLE payment_transactions ADD COLUMN checkout_url"));
		assertEquals(1, countContaining(executed, "ALTER TABLE payment_transactions ADD COLUMN qr_image_url"));
		assertEquals(1, countContaining(executed, "ALTER TABLE bookings ADD COLUMN buyer_name"));
		assertEquals(1, countContaining(executed, "ALTER TABLE bookings ADD COLUMN buyer_phone"));
		assertEquals(1, countContaining(executed, "ALTER TABLE bookings ADD COLUMN sales_channel"));
		assertEquals(1, countContaining(executed, "ALTER TABLE bookings ADD COLUMN sold_by_staff_user_id"));
		assertEquals(1, countContaining(executed, "ALTER TABLE bookings MODIFY COLUMN user_id"));
		assertEquals(1, countContaining(executed, "ALTER TABLE tickets MODIFY COLUMN current_owner_id"));
		int lastPaymentUrlAlter = Math.max(
				indexContaining(executed, "ALTER TABLE payment_transactions ADD COLUMN checkout_url"),
				indexContaining(executed, "ALTER TABLE payment_transactions ADD COLUMN qr_image_url"));
		int firstBookingAlter = indexContaining(executed, "ALTER TABLE bookings ADD COLUMN buyer_name");
		assertTrue(lastPaymentUrlAlter < firstBookingAlter, executed.toString());

		assertEquals("LM-1", jdbcTemplate.queryForObject(
				"SELECT booking_code FROM bookings WHERE id = 1", String.class));
		assertEquals(7L, jdbcTemplate.queryForObject(
				"SELECT user_id FROM bookings WHERE id = 1", Long.class));
		assertEquals("ONLINE", jdbcTemplate.queryForObject(
				"SELECT sales_channel FROM bookings WHERE id = 1", String.class));
		assertEquals("YES", jdbcTemplate.queryForObject("""
				SELECT IS_NULLABLE FROM information_schema.columns
				WHERE LOWER(table_name) = 'bookings' AND LOWER(column_name) = 'user_id'
				""", String.class));
		assertEquals("YES", jdbcTemplate.queryForObject("""
				SELECT IS_NULLABLE FROM information_schema.columns
				WHERE LOWER(table_name) = 'tickets' AND LOWER(column_name) = 'current_owner_id'
				""", String.class));
	}

	@Test
	void postConstructRunsPaymentUrlColumnsBeforeBookingColumnsExactlyOnce() {
		try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
			CountingInitializer initializer = new CountingInitializer(jdbcTemplate);
			context.registerBean(CountingInitializer.class, () -> initializer);
			context.refresh();

			assertEquals(List.of("paymentUrlColumns", "bookingColumns"), initializer.calls);
		}
	}

	private static int countContaining(List<String> sql, String fragment) {
		return (int) sql.stream().filter(statement -> statement.contains(fragment)).count();
	}

	private static int indexContaining(List<String> sql, String fragment) {
		for (int index = 0; index < sql.size(); index++) {
			if (sql.get(index).contains(fragment)) {
				return index;
			}
		}
		return -1;
	}

	static final class CountingInitializer extends BookingSchemaInitializer {

		final List<String> calls = new ArrayList<>();

		CountingInitializer(JdbcTemplate jdbcTemplate) {
			super(jdbcTemplate);
		}

		@Override
		void ensurePaymentUrlColumns() {
			calls.add("paymentUrlColumns");
			super.ensurePaymentUrlColumns();
		}

		@Override
		void ensureBookingColumns() {
			calls.add("bookingColumns");
			super.ensureBookingColumns();
		}
	}

	static final class RecordingJdbcTemplate extends JdbcTemplate {

		final List<String> executedSql = new ArrayList<>();

		RecordingJdbcTemplate(DriverManagerDataSource dataSource) {
			super(dataSource);
		}

		@Override
		public void execute(String sql) {
			executedSql.add(sql);
			super.execute(sql);
		}
	}
}
