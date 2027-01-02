package com.cinema.management.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import com.cinema.management.booking.customer.CustomerBookingService;
import com.cinema.management.booking.support.SeatHoldService;
import com.cinema.management.catalog.MovieCatalogService;
import com.cinema.management.chat.ChatDtos.ChatRequest;
import com.cinema.management.chat.ChatDtos.ChatResponse;
import com.cinema.management.chat.ChatLlmClient.Reply;
import com.cinema.management.chat.ChatLlmClient.ToolCall;
import com.cinema.management.chat.store.ChatConversationStore;
import com.cinema.management.chat.tool.ChatToolService;
import com.cinema.management.cinema.showtime.SeatMapService;
import com.cinema.management.cinema.showtime.ShowtimeService;
import com.cinema.management.common.ApiException;

import tools.jackson.databind.ObjectMapper;

public class ChatServiceTest {

	private static final long CUSTOMER_ID = 94001;
	private static final long OTHER_CUSTOMER_ID = 94002;
	private static final long MOVIE_ID = 94003;
	private static final long CINEMA_ID = 94004;
	private static final long AUDITORIUM_ID = 94005;
	private static final long SEAT_TYPE_ID = 94006;
	private static final long SHOWTIME_ID = 94007;
	private static final long FIRST_SEAT_ID = 94101;
	private static final long SECOND_SEAT_ID = 94102;
	private static final long FIRST_SHOWTIME_SEAT_ID = 94201;
	private static final long SECOND_SHOWTIME_SEAT_ID = 94202;

	private JdbcTemplate jdbcTemplate;
	private ScriptedLlmClient llmClient;
	private ChatService chatService;

	@BeforeEach
	void setUp() {
		DriverManagerDataSource dataSource = new DriverManagerDataSource(
				"jdbc:h2:mem:cinema_test_chat;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
		jdbcTemplate = new JdbcTemplate(dataSource);
		createTables();
		llmClient = new ScriptedLlmClient();
		ObjectMapper objectMapper = new ObjectMapper();
		CustomerBookingService bookingService = new CustomerBookingService(
				jdbcTemplate, new SeatHoldService(jdbcTemplate));
		MovieCatalogService movieCatalogService = new MovieCatalogService(jdbcTemplate) {
			@Override
			public List<Map<String, Object>> browse(String query, String status) {
				Map<String, Object> movie = new LinkedHashMap<>();
				movie.put("id", MOVIE_ID);
				movie.put("title", "Phim Chat");
				movie.put("genres", "Hành động");
				movie.put("duration_minutes", 100);
				movie.put("status", "NOW_SHOWING");
				movie.put("showing_start_date", LocalDate.now(ZoneOffset.UTC).minusDays(1));
				movie.put("showing_end_date", LocalDate.now(ZoneOffset.UTC).plusDays(10));
				movie.put("synopsis", "Phim thử nghiệm chatbot");
				return List.of(movie);
			}
		};
		ChatConversationStore conversationStore = new ChatConversationStore(jdbcTemplate, objectMapper);
		ChatToolService chatToolService = new ChatToolService(
				jdbcTemplate, movieCatalogService, new ShowtimeService(jdbcTemplate), new SeatMapService(jdbcTemplate));
		chatService = new ChatService(llmClient, bookingService, conversationStore, chatToolService, 10);
	}

	@Test
	void repliesWithMovieConsultationAndStoresConversation() {
		llmClient.enqueue(new Reply("Phim \"Phim Chat\" đang chiếu, dài 100 phút.", List.of()));

		ChatResponse response = chatService.sendMessage(CUSTOMER_ID,
				new ChatRequest(null, "Có phim gì hay không?"));

		assertEquals("Phim \"Phim Chat\" đang chiếu, dài 100 phút.", response.reply());
		assertNull(response.booking());
		assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM chat_conversations", Integer.class));
		assertEquals(1, jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM chat_messages WHERE conversation_id = ? AND role = 'user'",
				Integer.class, response.conversationId()));
		assertEquals(1, jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM chat_messages WHERE conversation_id = ? AND role = 'assistant'",
				Integer.class, response.conversationId()));
	}

	@Test
	void passesShowtimeToolResultBackToModel() {
		llmClient.enqueue(new Reply("", List.of(new ToolCall("list_showtimes",
				Map.of("movieId", MOVIE_ID)))));
		llmClient.enqueue(new Reply("Có suất chiếu vào ngày mai.", List.of()));

		ChatResponse response = chatService.sendMessage(CUSTOMER_ID,
				new ChatRequest(null, "Lịch chiếu phim Phim Chat?"));

		assertEquals("Có suất chiếu vào ngày mai.", response.reply());
		assertEquals(2, llmClient.calls.size());
		List<Map<String, Object>> secondCallMessages = llmClient.calls.get(lastIndex(llmClient.calls));
		Map<String, Object> toolMessage = secondCallMessages.get(secondCallMessages.size() - 1);
		assertEquals("tool", toolMessage.get("role"));
		assertEquals("list_showtimes", toolMessage.get("tool_name"));
		String toolContent = String.valueOf(toolMessage.get("content"));
		assertTrue(toolContent.contains("\"showtimeId\":" + SHOWTIME_ID), toolContent);
		assertTrue(toolContent.contains("Phim Chat"), toolContent);
	}

	@Test
	void looksUpSeatsForShowtime() {
		llmClient.enqueue(new Reply("", List.of(new ToolCall("get_seats",
				Map.of("showtimeId", SHOWTIME_ID)))));
		llmClient.enqueue(new Reply("Còn trống ghế A1 và A2.", List.of()));

		chatService.sendMessage(CUSTOMER_ID, new ChatRequest(null, "Suất đó còn ghế nào?"));

		List<Map<String, Object>> messages = llmClient.calls.get(lastIndex(llmClient.calls));
		String toolContent = String.valueOf(messages.get(messages.size() - 1).get("content"));
		assertTrue(toolContent.contains("\"seatCode\":\"A1\""), toolContent);
		assertTrue(toolContent.contains("\"status\":\"AVAILABLE\""), toolContent);
	}

	@Test
	void listsMoviesThroughTool() {
		llmClient.enqueue(new Reply("", List.of(new ToolCall("list_movies", Map.of("query", "Chat")))));
		llmClient.enqueue(new Reply("Có phim Phim Chat.", List.of()));

		chatService.sendMessage(CUSTOMER_ID, new ChatRequest(null, "Tìm phim Chat"));

		List<Map<String, Object>> messages = llmClient.calls.get(lastIndex(llmClient.calls));
		String toolContent = String.valueOf(messages.get(messages.size() - 1).get("content"));
		assertTrue(toolContent.contains("Phim Chat"), toolContent);
	}

	@Test
	void preparesBookingThenBookSeatsOnlyAfterConfirmation() {
		llmClient.enqueue(new Reply("", List.of(new ToolCall("prepare_booking",
				Map.of("showtimeId", SHOWTIME_ID, "seatIds", List.of(FIRST_SEAT_ID))))));
		llmClient.enqueue(new Reply("Bạn có muốn giữ ghế A1 không?", List.of()));

		ChatResponse pendingResponse = chatService.sendMessage(CUSTOMER_ID,
				new ChatRequest(null, "Đặt ghế A1 cho suất chiếu này"));

		assertTrue(pendingResponse.reply().contains("xác nhận"), pendingResponse.reply());
		assertTrue(pendingResponse.reply().contains("A1"), pendingResponse.reply());
		assertNull(pendingResponse.booking());
		assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM bookings", Integer.class));
		assertEquals("PENDING", jdbcTemplate.queryForObject(
				"SELECT status FROM chat_actions ORDER BY id DESC LIMIT 1", String.class));
		assertEquals("AVAILABLE", jdbcTemplate.queryForObject(
				"SELECT status FROM showtime_seats WHERE id = ?", String.class, FIRST_SHOWTIME_SEAT_ID));

		ChatResponse confirmed = chatService.sendMessage(CUSTOMER_ID,
				new ChatRequest(pendingResponse.conversationId(), "Xác nhận"));

		assertNotNull(confirmed.booking());
		assertTrue(String.valueOf(confirmed.booking().get("booking_code")).startsWith("LM-"));
		assertEquals(2, llmClient.calls.size());
		assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM bookings", Integer.class));
		long bookingId = ((Number) confirmed.booking().get("id")).longValue();
		assertEquals("HELD", jdbcTemplate.queryForObject(
				"SELECT status FROM showtime_seats WHERE id = ?", String.class, FIRST_SHOWTIME_SEAT_ID));
		assertEquals(bookingId, jdbcTemplate.queryForObject(
				"SELECT active_booking_id FROM showtime_seats WHERE id = ?", Long.class, FIRST_SHOWTIME_SEAT_ID));
		assertEquals("SUCCESS", jdbcTemplate.queryForObject(
				"SELECT status FROM chat_actions ORDER BY id DESC LIMIT 1", String.class));
		assertEquals(bookingId, jdbcTemplate.queryForObject(
				"SELECT booking_id FROM chat_actions ORDER BY id DESC LIMIT 1", Long.class));
	}

	@Test
	void cancelsPendingBookingWhenCustomerSaysNo() {
		llmClient.enqueue(new Reply("", List.of(new ToolCall("prepare_booking",
				Map.of("showtimeId", SHOWTIME_ID, "seatIds", List.of(FIRST_SEAT_ID))))));
		llmClient.enqueue(new Reply("Bạn có muốn giữ ghế A1 không?", List.of()));
		ChatResponse pending = chatService.sendMessage(CUSTOMER_ID,
				new ChatRequest(null, "Đặt ghế A1"));

		ChatResponse cancelled = chatService.sendMessage(CUSTOMER_ID,
				new ChatRequest(pending.conversationId(), "Không, hủy nhé"));

		assertTrue(cancelled.reply().contains("Đã hủy"), cancelled.reply());
		assertNull(cancelled.booking());
		assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM bookings", Integer.class));
		assertEquals("CANCELLED", jdbcTemplate.queryForObject(
				"SELECT status FROM chat_actions ORDER BY id DESC LIMIT 1", String.class));
	}

	@Test
	void reportsUnavailableSeatWithoutCreatingPendingAction() {
		jdbcTemplate.update("UPDATE showtime_seats SET status = 'BOOKED' WHERE id = ?", FIRST_SHOWTIME_SEAT_ID);
		llmClient.enqueue(new Reply("", List.of(new ToolCall("prepare_booking",
				Map.of("showtimeId", SHOWTIME_ID, "seatIds", List.of(FIRST_SEAT_ID))))));
		llmClient.enqueue(new Reply("Ghế A1 đã có người đặt, bạn chọn ghế khác nhé.", List.of()));

		ChatResponse response = chatService.sendMessage(CUSTOMER_ID,
				new ChatRequest(null, "Đặt ghế A1"));

		assertEquals("Ghế A1 đã có người đặt, bạn chọn ghế khác nhé.", response.reply());
		assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM chat_actions", Integer.class));
		List<Map<String, Object>> messages = llmClient.calls.get(lastIndex(llmClient.calls));
		String toolContent = String.valueOf(messages.get(messages.size() - 1).get("content"));
		assertTrue(toolContent.contains("không còn trống"), toolContent);
	}

	@Test
	void rejectsAccessToAnotherCustomersConversation() {
		llmClient.enqueue(new Reply("Xin chào!", List.of()));
		ChatResponse response = chatService.sendMessage(CUSTOMER_ID, new ChatRequest(null, "Xin chào"));

		ApiException exception = assertThrows(ApiException.class, () -> chatService.sendMessage(
				OTHER_CUSTOMER_ID, new ChatRequest(response.conversationId(), "Đọc trộm hội thoại")));

		assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
	}

	@Test
	void storesToolCallsInConversationHistory() {
		llmClient.enqueue(new Reply("", List.of(new ToolCall("list_showtimes", Map.of("movieId", MOVIE_ID)))));
		llmClient.enqueue(new Reply("Có suất chiếu.", List.of()));
		ChatResponse response = chatService.sendMessage(CUSTOMER_ID, new ChatRequest(null, "Lịch chiếu"));

		assertEquals(1, jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM chat_messages
				WHERE conversation_id = ? AND role = 'tool'
				""", Integer.class, response.conversationId()));
		assertEquals(1, jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM chat_messages
				WHERE conversation_id = ? AND role = 'assistant' AND tool_calls IS NOT NULL AND content = ''
				""", Integer.class, response.conversationId()));
		assertTrue(llmClient.calls.get(0).size() >= 2);
	}

	private static int lastIndex(List<?> list) {
		return list.size() - 1;
	}

	private void createTables() {
		jdbcTemplate.execute("""
				CREATE ALIAS IF NOT EXISTS UTC_TIMESTAMP
				FOR "com.cinema.management.chat.ChatServiceTest.utcTimestamp"
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS movies (
					id BIGINT PRIMARY KEY, title VARCHAR(200), synopsis TEXT,
					duration_minutes INT, release_date DATE,
					showing_start_date DATE, showing_end_date DATE,
					poster_url VARCHAR(2048), trailer_url VARCHAR(2048)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS cinemas (
					id BIGINT PRIMARY KEY, name VARCHAR(100), address VARCHAR(255), status VARCHAR(32)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS auditoriums (
					id BIGINT PRIMARY KEY, cinema_id BIGINT, name VARCHAR(100), status VARCHAR(32),
					seat_rows INT, seat_columns INT
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS seat_types (id BIGINT PRIMARY KEY, type_code VARCHAR(32))
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS seats (
					id BIGINT PRIMARY KEY, auditorium_id BIGINT, seat_row VARCHAR(3),
					seat_number INT, seat_code VARCHAR(10), seat_type_id BIGINT, status VARCHAR(32)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS showtimes (
					id BIGINT PRIMARY KEY, movie_id BIGINT, auditorium_id BIGINT,
					starts_at TIMESTAMP, ends_at TIMESTAMP, regular_price_vnd BIGINT,
					vip_price_vnd BIGINT, status VARCHAR(32)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS showtime_seats (
					id BIGINT PRIMARY KEY, showtime_id BIGINT, auditorium_id BIGINT,
					seat_id BIGINT, status VARCHAR(32), active_booking_id BIGINT,
					hold_expires_at TIMESTAMP
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS bookings (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, booking_code VARCHAR(40),
					user_id BIGINT, showtime_id BIGINT, status VARCHAR(32),
					total_amount_vnd BIGINT, expires_at TIMESTAMP, created_at TIMESTAMP
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS booking_seats (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, booking_id BIGINT,
					showtime_id BIGINT, showtime_seat_id BIGINT, price_vnd BIGINT
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS payment_transactions (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, booking_id BIGINT, status VARCHAR(32)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS tickets (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, ticket_code VARCHAR(64),
					booking_seat_id BIGINT, status VARCHAR(32)
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS chat_conversations (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, title VARCHAR(255),
					created_at TIMESTAMP, updated_at TIMESTAMP
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS chat_messages (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, conversation_id BIGINT,
					role VARCHAR(20), content CLOB, tool_calls CLOB, tool_call_id VARCHAR(64),
					created_at TIMESTAMP
				)
				""");
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS chat_actions (
					id BIGINT AUTO_INCREMENT PRIMARY KEY, conversation_id BIGINT,
					message_id BIGINT, action_type VARCHAR(40), status VARCHAR(20),
					booking_id BIGINT, payload CLOB, created_at TIMESTAMP
				)
				""");

		for (String table : List.of("chat_actions", "chat_messages", "chat_conversations", "tickets",
				"payment_transactions", "booking_seats", "bookings", "showtime_seats",
				"showtimes", "seats", "seat_types", "auditoriums", "cinemas", "movies")) {
			jdbcTemplate.update("DELETE FROM " + table);
		}

		LocalDateTime startsAt = LocalDateTime.now(ZoneOffset.UTC).plusHours(2);
		LocalDate today = LocalDate.now(ZoneOffset.UTC);
		jdbcTemplate.update("""
				INSERT INTO movies (id, title, synopsis, duration_minutes, release_date,
					showing_start_date, showing_end_date)
				VALUES (?, 'Phim Chat', 'Phim thử nghiệm chatbot', 100, ?, ?, ?)
				""", MOVIE_ID, today.minusDays(5), today.minusDays(1), today.plusDays(10));
		jdbcTemplate.update("INSERT INTO cinemas (id, name, address, status) VALUES (?, 'Rạp Chat', 'Địa chỉ', 'ACTIVE')", CINEMA_ID);
		jdbcTemplate.update("""
				INSERT INTO auditoriums (id, cinema_id, name, status, seat_rows, seat_columns)
				VALUES (?, ?, 'Phòng 1', 'ACTIVE', 2, 2)
				""", AUDITORIUM_ID, CINEMA_ID);
		jdbcTemplate.update("INSERT INTO seat_types (id, type_code) VALUES (?, 'REGULAR')", SEAT_TYPE_ID);
		jdbcTemplate.update("""
				INSERT INTO seats (id, auditorium_id, seat_row, seat_number, seat_code, seat_type_id, status)
				VALUES (?, ?, 'A', 1, 'A1', ?, 'ACTIVE'), (?, ?, 'A', 2, 'A2', ?, 'ACTIVE')
				""", FIRST_SEAT_ID, AUDITORIUM_ID, SEAT_TYPE_ID, SECOND_SEAT_ID, AUDITORIUM_ID, SEAT_TYPE_ID);
		jdbcTemplate.update("""
				INSERT INTO showtimes (id, movie_id, auditorium_id, starts_at, ends_at,
					regular_price_vnd, vip_price_vnd, status)
				VALUES (?, ?, ?, ?, ?, 100000, 150000, 'SCHEDULED')
				""", SHOWTIME_ID, MOVIE_ID, AUDITORIUM_ID, Timestamp.valueOf(startsAt),
				Timestamp.valueOf(startsAt.plusHours(2)));
		jdbcTemplate.update("""
				INSERT INTO showtime_seats (id, showtime_id, auditorium_id, seat_id, status)
				VALUES (?, ?, ?, ?, 'AVAILABLE'), (?, ?, ?, ?, 'AVAILABLE')
				""", FIRST_SHOWTIME_SEAT_ID, SHOWTIME_ID, AUDITORIUM_ID, FIRST_SEAT_ID,
				SECOND_SHOWTIME_SEAT_ID, SHOWTIME_ID, AUDITORIUM_ID, SECOND_SEAT_ID);
	}

	public static Timestamp utcTimestamp() {
		return Timestamp.valueOf(LocalDateTime.now(ZoneOffset.UTC));
	}

	private static final class ScriptedLlmClient implements ChatLlmClient {

		private final Deque<Reply> replies = new ArrayDeque<>();
		private final List<List<Map<String, Object>>> calls = new ArrayList<>();

		void enqueue(Reply reply) {
			replies.add(reply);
		}

		@Override
		public Reply chat(List<Map<String, Object>> messages, List<Map<String, Object>> tools) {
			calls.add(new ArrayList<>(messages));
			if (replies.isEmpty()) {
				throw new IllegalStateException("No scripted LLM reply left");
			}
			return replies.removeFirst();
		}
	}
}
