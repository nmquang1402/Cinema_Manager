package com.cinema.management.catalog.schema;

import java.util.List;

import jakarta.annotation.PostConstruct;

import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class MovieSchemaInitializer {

	private final JdbcTemplate jdbcTemplate;

	public MovieSchemaInitializer(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@PostConstruct
	void ensureShowingPeriodColumns() {
		String schemaExpression = jdbcTemplate.execute((ConnectionCallback<String>) connection ->
				"MySQL".equalsIgnoreCase(connection.getMetaData().getDatabaseProductName())
						? "DATABASE()" : "CURRENT_SCHEMA()");
		Integer movieTableCount = jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM information_schema.tables
				WHERE LOWER(table_name) = 'movies'
					AND table_schema = %s
				""".formatted(schemaExpression), Integer.class);
		if (movieTableCount == null || movieTableCount == 0) {
			return;
		}
		for (String column : List.of("showing_start_date", "showing_end_date")) {
			Integer count = jdbcTemplate.queryForObject("""
					SELECT COUNT(*) FROM information_schema.columns
					WHERE LOWER(table_name) = 'movies'
						AND LOWER(column_name) = ?
						AND table_schema = %s
					""".formatted(schemaExpression), Integer.class, column);
			if (count == null || count == 0) {
				jdbcTemplate.execute("ALTER TABLE movies ADD COLUMN " + column + " DATE NULL");
			}
		}
		Integer statusIndexCount = jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM information_schema.statistics
				WHERE table_schema = %s
					AND table_name = 'movies'
					AND index_name = 'idx_movies_status_release'
				""".formatted(schemaExpression), Integer.class);
		if (statusIndexCount != null && statusIndexCount > 0) {
			jdbcTemplate.execute("ALTER TABLE movies DROP INDEX idx_movies_status_release");
		}
		Integer statusColumnCount = jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM information_schema.columns
				WHERE LOWER(table_name) = 'movies'
					AND LOWER(column_name) = 'status'
					AND table_schema = %s
				""".formatted(schemaExpression), Integer.class);
		if (statusColumnCount != null && statusColumnCount > 0) {
			jdbcTemplate.execute("ALTER TABLE movies DROP COLUMN status");
		}
	}
}
