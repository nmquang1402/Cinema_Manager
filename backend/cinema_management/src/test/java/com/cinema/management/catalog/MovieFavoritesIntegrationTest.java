package com.cinema.management.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:cinema_test_favorites;MODE=MySQL;DB_CLOSE_DELAY=-1")
class MovieFavoritesIntegrationTest {

	private record MovieFixture(long id, String title) {
	}

	private record CustomerSession(String email, MockHttpSession session) {
	}

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@BeforeEach
	void createMovieTables() {
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS movies (
					id BIGINT AUTO_INCREMENT PRIMARY KEY,
					title VARCHAR(255) NOT NULL,
					synopsis VARCHAR(1000),
					duration_minutes INT NOT NULL,
					release_date DATE,
					showing_start_date DATE,
					showing_end_date DATE,
					poster_url VARCHAR(2048),
					trailer_url VARCHAR(2048)
				)
				""");
		jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS genres (id BIGINT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(80))");
		jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS movie_genres (movie_id BIGINT, genre_id BIGINT)");
		jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS movie_people (id BIGINT AUTO_INCREMENT PRIMARY KEY, full_name VARCHAR(150))");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS movie_credits (
					movie_id BIGINT, person_id BIGINT, credit_type VARCHAR(32)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS movie_favorites (
					user_id BIGINT NOT NULL, movie_id BIGINT NOT NULL,
					created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
					PRIMARY KEY (user_id, movie_id)
				)
				""");
	}

	@Test
	void customerCanSaveListAndRemoveFavoriteMovies() throws Exception {
		MovieFixture movie = createMovie();
		CustomerSession customer = registerAndLogin();
		CustomerSession anotherCustomer = registerAndLogin();

		mockMvc.perform(post("/api/customer/movies/{movieId}/favorite", movie.id())
				.session(customer.session()).with(csrf()))
				.andExpect(status().isNoContent());
		mockMvc.perform(post("/api/customer/movies/{movieId}/favorite", movie.id())
				.session(anotherCustomer.session()).with(csrf()))
				.andExpect(status().isNoContent());
		mockMvc.perform(get("/api/customer/movies/favorites").session(customer.session()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].ID").value(movie.id()))
				.andExpect(jsonPath("$[0].TITLE").value(movie.title()));

		mockMvc.perform(delete("/api/customer/movies/{movieId}/favorite", movie.id())
				.session(customer.session()).with(csrf()))
				.andExpect(status().isNoContent());
		mockMvc.perform(delete("/api/customer/movies/{movieId}/favorite", movie.id())
				.session(customer.session()).with(csrf()))
				.andExpect(status().isNoContent());
		mockMvc.perform(get("/api/customer/movies/favorites").session(customer.session()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$").isEmpty());
		mockMvc.perform(get("/api/customer/movies/favorites").session(anotherCustomer.session()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].ID").value(movie.id()));
	}

	@Test
	void savingSameMovieDoesNotDuplicateFavorite() throws Exception {
		MovieFixture movie = createMovie();
		CustomerSession customer = registerAndLogin();

		for (int i = 0; i < 2; i++) {
			mockMvc.perform(post("/api/customer/movies/{movieId}/favorite", movie.id())
					.session(customer.session()).with(csrf()))
					.andExpect(status().isNoContent());
		}

		long userId = jdbcTemplate.queryForObject(
				"SELECT id FROM users WHERE email = ?",
				Long.class,
				customer.email());
		assertEquals(1, jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM movie_favorites WHERE user_id = ? AND movie_id = ?",
				Integer.class,
				userId,
				movie.id()));
	}

	@Test
	void customerCannotReadFavoritesWithoutCustomerRole() throws Exception {
		mockMvc.perform(get("/api/customer/movies/favorites")
				.with(user("staff-user").roles("STAFF")))
				.andExpect(status().isForbidden());
	}

	private MovieFixture createMovie() {
		String title = "Favorite " + UUID.randomUUID();
		jdbcTemplate.update("""
				INSERT INTO movies (title, duration_minutes, release_date)
				VALUES (?, 100, CURRENT_DATE)
				""", title);
		long movieId = jdbcTemplate.queryForObject(
				"SELECT id FROM movies WHERE title = ?",
				Long.class,
				title);
		return new MovieFixture(movieId, title);
	}

	private CustomerSession registerAndLogin() throws Exception {
		String email = "favorite-" + UUID.randomUUID() + "@example.com";
		jdbcTemplate.update("""
				INSERT INTO users (email, full_name, password, status, created_at)
				VALUES (?, ?, ?, 'ACTIVE', CURRENT_TIMESTAMP)
				""", email, "Favorite Guest", passwordEncoder.encode("safe-password-123"));
		Long userId = jdbcTemplate.queryForObject(
				"SELECT id FROM users WHERE email = ?", Long.class, email);
		Long customerRoleId = jdbcTemplate.queryForObject(
				"SELECT id FROM roles WHERE role_code = 'CUSTOMER'", Long.class);
		jdbcTemplate.update(
				"INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)", userId, customerRoleId);

		MockHttpSession session = (MockHttpSession) mockMvc.perform(post("/api/auth/login").with(csrf())
				.contentType("application/json")
				.content("""
						{"email":"%s","password":"safe-password-123"}
						""".formatted(email)))
				.andExpect(status().isOk())
				.andReturn().getRequest().getSession(false);
		return new CustomerSession(email, session);
	}
}
