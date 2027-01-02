package com.cinema.management.catalog.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class MovieSchemaInitializerTest {

	private JdbcTemplate jdbcTemplate;
	private RecordingJdbcTemplate recordingJdbcTemplate;

	@BeforeEach
	void setUp() {
		DriverManagerDataSource dataSource = new DriverManagerDataSource(
				"jdbc:h2:mem:movie_schema_initializer_test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
				"sa", "");
		recordingJdbcTemplate = new RecordingJdbcTemplate(dataSource);
		jdbcTemplate = recordingJdbcTemplate;
		jdbcTemplate.execute("DROP ALL OBJECTS");
		// H2 không có INFORMATION_SCHEMA.STATISTICS như MySQL; tạo bảng thay thế để kiểm tra nhánh DROP INDEX.
		jdbcTemplate.execute("""
				CREATE TABLE information_schema.statistics (
					table_schema VARCHAR(100), table_name VARCHAR(100), index_name VARCHAR(100)
				)
				""");
	}

	@Test
	void completeSchemaRunsNoAlterAndKeepsData() {
		jdbcTemplate.execute("""
				CREATE TABLE movies (
					id BIGINT PRIMARY KEY, title VARCHAR(255),
					showing_start_date DATE, showing_end_date DATE
				)
				""");
		jdbcTemplate.update("INSERT INTO movies (id, title) VALUES (1, 'Phim đủ cột')");
		recordingJdbcTemplate.executedSql.clear();

		new MovieSchemaInitializer(jdbcTemplate).ensureShowingPeriodColumns();

		assertEquals(List.of(), recordingJdbcTemplate.executedSql);
		assertEquals("Phim đủ cột", jdbcTemplate.queryForObject(
				"SELECT title FROM movies WHERE id = 1", String.class));
	}

	@Test
	void missingColumnsAreAddedAndLegacyStatusIsDroppedInOrder() {
		jdbcTemplate.execute("""
				CREATE TABLE movies (id BIGINT PRIMARY KEY, title VARCHAR(255), status VARCHAR(16))
				""");
		jdbcTemplate.execute("CREATE INDEX idx_movies_status_release ON movies (status)");
		jdbcTemplate.update("INSERT INTO movies (id, title, status) VALUES (1, 'Phim cũ', 'NOW_SHOWING')");
		jdbcTemplate.update("""
				INSERT INTO information_schema.statistics (table_schema, table_name, index_name)
				VALUES (CURRENT_SCHEMA(), 'movies', 'idx_movies_status_release')
				""");
		recordingJdbcTemplate.executedSql.clear();

		new MovieSchemaInitializer(jdbcTemplate).ensureShowingPeriodColumns();

		List<String> executed = recordingJdbcTemplate.executedSql;
		assertEquals(4, executed.size(), executed.toString());
		assertTrue(executed.get(0).contains("ALTER TABLE movies ADD COLUMN showing_start_date DATE NULL"));
		assertTrue(executed.get(1).contains("ALTER TABLE movies ADD COLUMN showing_end_date DATE NULL"));
		assertTrue(executed.get(2).contains("ALTER TABLE movies DROP INDEX idx_movies_status_release"));
		assertTrue(executed.get(3).contains("ALTER TABLE movies DROP COLUMN status"));

		assertEquals("Phim cũ", jdbcTemplate.queryForObject(
				"SELECT title FROM movies WHERE id = 1", String.class));
		assertEquals(1, jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM information_schema.columns
				WHERE LOWER(table_name) = 'movies' AND LOWER(column_name) = 'showing_start_date'
				""", Integer.class));
		assertEquals(1, jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM information_schema.columns
				WHERE LOWER(table_name) = 'movies' AND LOWER(column_name) = 'showing_end_date'
				""", Integer.class));
		assertEquals(0, jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM information_schema.columns
				WHERE LOWER(table_name) = 'movies' AND LOWER(column_name) = 'status'
				""", Integer.class));
	}

	@Test
	void postConstructRunsShowingPeriodStepExactlyOnce() {
		try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
			CountingInitializer initializer = new CountingInitializer(jdbcTemplate);
			context.registerBean(CountingInitializer.class, () -> initializer);
			context.refresh();

			assertEquals(1, initializer.calls);
		}
	}

	static final class CountingInitializer extends MovieSchemaInitializer {

		int calls;

		CountingInitializer(JdbcTemplate jdbcTemplate) {
			super(jdbcTemplate);
		}

		@Override
		void ensureShowingPeriodColumns() {
			calls++;
			super.ensureShowingPeriodColumns();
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
