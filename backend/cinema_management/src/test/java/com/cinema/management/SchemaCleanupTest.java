package com.cinema.management;

import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class SchemaCleanupTest {

	private static final List<String> REMOVED_FEATURES = List.of(
			"ticket_passes",
			"ticket_pass_id",
			"PASS_PENDING",
			"movie_views",
			"user_genre_preferences");

	@Test
	void backendSchemaNoLongerContainsTicketMarketOrMovieSuggestions() throws IOException {
		String schema = new ClassPathResource("schema.sql").getContentAsString(StandardCharsets.UTF_8);

		assertRemovedFeatures(schema);
	}

	@Test
	void dataSchemaAndSampleDataNoLongerContainRemovedFeatures() throws IOException {
		Path root = repositoryRoot();
		String schema = Files.readString(root.resolve("data/cinema_manager_schema.sql"));
		String sampleData = Files.readString(root.resolve("data/cinema_manager_sample_data.sql"));

		assertRemovedFeatures(schema);
		assertRemovedFeatures(sampleData);
	}

	private static void assertRemovedFeatures(String sql) {
		for (String feature : REMOVED_FEATURES) {
			assertFalse(sql.contains(feature), () -> "CSDL vẫn còn thành phần đã gỡ: " + feature);
		}
	}

	private static Path repositoryRoot() {
		Path current = Path.of(System.getProperty("user.dir")).toAbsolutePath();
		while (current != null && !Files.exists(current.resolve("data/cinema_manager_schema.sql"))) {
			current = current.getParent();
		}
		if (current == null) {
			throw new IllegalStateException("Không tìm thấy thư mục data của dự án");
		}
		return current;
	}
}
