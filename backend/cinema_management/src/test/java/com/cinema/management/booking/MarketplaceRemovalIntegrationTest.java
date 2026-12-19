package com.cinema.management.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:cinema_test_marketplace;MODE=MySQL;DB_CLOSE_DELAY=-1")
class MarketplaceRemovalIntegrationTest {

	private static final Set<String> REMOVED_CUSTOMER_ROUTES = Set.of(
			"/api/customer/ticket-passes",
			"/api/customer/tickets/{ticketId}/pass",
			"/api/customer/ticket-passes/{passId}/purchase",
			"/api/customer/ticket-passes/{passId}",
			"/api/customer/movies/recommendations",
			"/api/customer/movies/{movieId}/view");

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	@Qualifier("requestMappingHandlerMapping")
	private RequestMappingHandlerMapping handlerMapping;

	@BeforeEach
	void preserveHistoricalTicketPass() {
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS ticket_passes (
					id BIGINT PRIMARY KEY, status VARCHAR(32) NOT NULL
				)
				""");
		jdbcTemplate.update("""
				INSERT INTO ticket_passes (id, status) VALUES (71001, 'LISTED')
				""");
	}

	@Test
	void customerTicketPassEndpointsAreNoLongerExposed() {
		Set<String> mappedRoutes = handlerMapping.getHandlerMethods().keySet().stream()
				.flatMap(mapping -> mapping.getPatternValues().stream())
				.collect(java.util.stream.Collectors.toSet());

		assertTrue(REMOVED_CUSTOMER_ROUTES.stream().noneMatch(mappedRoutes::contains));
		assertEquals("LISTED", jdbcTemplate.queryForObject(
				"SELECT status FROM ticket_passes WHERE id = 71001", String.class));
	}
}
