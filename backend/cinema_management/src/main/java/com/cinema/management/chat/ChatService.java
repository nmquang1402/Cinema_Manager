package com.cinema.management.chat;

import java.sql.Timestamp;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;

import com.cinema.management.booking.BookingService;
import com.cinema.management.catalog.MovieCatalogService;
import com.cinema.management.chat.ChatDtos.ChatRequest;
import com.cinema.management.chat.ChatDtos.ChatResponse;
import com.cinema.management.chat.ChatLlmClient.Reply;
import com.cinema.management.chat.ChatLlmClient.ToolCall;
import com.cinema.management.cinema.CinemaManagementService;
import com.cinema.management.common.ApiException;
import com.cinema.management.common.CinemaDtos.BookingRequest;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
public class ChatService {

	private static final int MAX_TOOL_STEPS = 4;
	private static final int MAX_SEATS_PER_BOOKING = 10;
	private static final Pattern CANCEL_PATTERN = Pattern.compile("\\b(khong|huy|thoi|dung|cancel)\\b");
	private static final Pattern CONFIRM_PATTERN = Pattern.compile(
			"xac nhan|dong y|\\bok\\b|\\boke\\b|\\byes\\b|\\bvang\\b|giu ghe|dat di|chot|dat luon|\\bco\\b");
	private static final DateTimeFormatter DISPLAY_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

	private static final String SYSTEM_PROMPT = """
			Bạn là trợ lý đặt vé của Lotte Cinema. Luôn trả lời bằng tiếng Việt, ngắn gọn, thân thiện.
			Chỉ dùng dữ liệu thật từ các công cụ (tools); không bịa tên phim, giờ chiếu, giá vé hay tình trạng ghế.
			Khi khách cần tư vấn: dùng list_movies, list_showtimes, get_seats để lấy dữ liệu thực tế.
			Khi khách muốn đặt vé: xác định đúng showtimeId và seatIds (số seatId, không phải mã ghế), kiểm tra ghế trống bằng get_seats rồi gọi prepare_booking.
			Sau khi prepare_booking trả về PENDING_CONFIRMATION, chỉ hỏi khách xác nhận; TUYỆT ĐỐI không nói đã đặt vé thành công.
			Hệ thống sẽ tự động hỏi xác nhận và tạo đơn khi khách trả lời xác nhận. Mỗi đơn tối đa 10 ghế.
			Thời gian trong dữ liệu công cụ đã được đổi sang giờ Việt Nam.
			""";

	private final ChatLlmClient llmClient;
	private final JdbcTemplate jdbcTemplate;
	private final ObjectMapper objectMapper;
	private final BookingService bookingService;
	private final MovieCatalogService movieCatalogService;
	private final CinemaManagementService cinemaManagementService;
	private final int maxHistoryMessages;

	public ChatService(
			ChatLlmClient llmClient,
			JdbcTemplate jdbcTemplate,
			ObjectMapper objectMapper,
			BookingService bookingService,
			MovieCatalogService movieCatalogService,
			CinemaManagementService cinemaManagementService,
			@Value("${app.chat.max-history-messages:10}") int maxHistoryMessages) {
		this.llmClient = llmClient;
		this.jdbcTemplate = jdbcTemplate;
		this.objectMapper = objectMapper;
		this.bookingService = bookingService;
		this.movieCatalogService = movieCatalogService;
		this.cinemaManagementService = cinemaManagementService;
		this.maxHistoryMessages = Math.max(2, maxHistoryMessages);
	}

	public ChatResponse sendMessage(long userId, ChatRequest request) {
		String message = request.message().trim();
		long conversationId = resolveConversation(userId, request.conversationId(), message);
		insertMessage(conversationId, "user", message, null, null);
		jdbcTemplate.update("UPDATE chat_conversations SET updated_at = CURRENT_TIMESTAMP WHERE id = ?",
				conversationId);

		PendingAction pending = findPendingAction(conversationId);
		if (pending != null) {
			String normalized = normalizeText(message);
			if (CANCEL_PATTERN.matcher(normalized).find()) {
				updateActionStatus(pending.id(), "CANCELLED", null);
				String reply = "Đã hủy yêu cầu giữ ghế " + pending.seatCodes() + ". "
						+ "Bạn muốn chọn ghế hoặc suất chiếu khác không?";
				insertMessage(conversationId, "assistant", reply, null, null);
				return new ChatResponse(conversationId, reply, null);
			}
			if (CONFIRM_PATTERN.matcher(normalized).find()) {
				return confirmPendingBooking(userId, conversationId, pending);
			}
			updateActionStatus(pending.id(), "CANCELLED", null);
		}

		List<Map<String, Object>> llmMessages = buildLlmMessages(conversationId);
		List<Map<String, Object>> tools = toolDefinitions();
		String reply = null;
		for (int step = 0; step < MAX_TOOL_STEPS; step++) {
			Reply llmReply = llmClient.chat(llmMessages, tools);
			if (llmReply.toolCalls() == null || llmReply.toolCalls().isEmpty()) {
				reply = llmReply.content() == null ? "" : llmReply.content().trim();
				break;
			}
			appendAssistantToolCalls(conversationId, llmMessages, llmReply);
			for (ToolCall call : llmReply.toolCalls()) {
				Map<String, Object> toolResult = executeTool(conversationId, call);
				String resultJson = toJson(toolResult);
				insertMessage(conversationId, "tool", resultJson, null, call.name());
				Map<String, Object> toolMessage = new LinkedHashMap<>();
				toolMessage.put("role", "tool");
				toolMessage.put("tool_name", call.name());
				toolMessage.put("content", resultJson);
				llmMessages.add(toolMessage);
			}
		}
		if (reply == null || reply.isBlank()) {
			reply = "Xin lỗi, tôi chưa thể xử lý yêu cầu này. Bạn vui lòng thử lại.";
		}
		PendingAction pendingAfter = findPendingAction(conversationId);
		if (pendingAfter != null) {
			reply = reply + "\n\nBạn có xác nhận giữ ghế " + pendingAfter.seatCodes() + " cho phim \""
					+ pendingAfter.movieTitle() + "\" (" + pendingAfter.cinemaName() + " - "
					+ pendingAfter.auditoriumName() + ", suất " + pendingAfter.startsAt() + ") không? "
					+ "Trả lời \"xác nhận\" để giữ ghế hoặc \"hủy\" để bỏ.";
		}
		insertMessage(conversationId, "assistant", reply, null, null);
		return new ChatResponse(conversationId, reply, null);
	}

	private ChatResponse confirmPendingBooking(long userId, long conversationId, PendingAction pending) {
		try {
			Map<String, Object> booking = bookingService.createBooking(
					userId, new BookingRequest(pending.showtimeId(), pending.seatIds()));
			Object bookingId = booking.get("id");
			long storedBookingId = bookingId instanceof Number number ? number.longValue() : 0L;
			updateActionStatus(pending.id(), "SUCCESS", storedBookingId == 0L ? null : storedBookingId);
			String reply = "Đã giữ ghế thành công! Mã đơn " + booking.get("booking_code") + " cho phim \""
					+ pending.movieTitle() + "\" - ghế " + pending.seatCodes() + " ("
					+ pending.cinemaName() + " - " + pending.auditoriumName() + ", suất "
					+ pending.startsAt() + "). Tổng tiền " + formatMoney(pending.totalAmountVnd()) + ". "
					+ "Vui lòng vào mục \"Đơn đặt vé\" để chọn phương thức thanh toán trong vòng 10 phút (hết hạn giữ ghế lúc "
					+ formatVietnamDateTime(booking.get("expires_at")) + ").";
			insertMessage(conversationId, "assistant", reply, null, null);
			return new ChatResponse(conversationId, reply, booking);
		} catch (ApiException exception) {
			updateActionStatus(pending.id(), "FAILED", null);
			String reply = "Không thể giữ ghế: " + exception.getMessage()
					+ ". Bạn chọn ghế khác giúp tôi nhé.";
			insertMessage(conversationId, "assistant", reply, null, null);
			return new ChatResponse(conversationId, reply, null);
		}
	}

	private void appendAssistantToolCalls(long conversationId, List<Map<String, Object>> llmMessages, Reply reply) {
		List<Map<String, Object>> toolCalls = new ArrayList<>();
		for (ToolCall call : reply.toolCalls()) {
			Map<String, Object> function = new LinkedHashMap<>();
			function.put("name", call.name());
			function.put("arguments", call.arguments());
			Map<String, Object> toolCall = new LinkedHashMap<>();
			toolCall.put("function", function);
			toolCalls.add(toolCall);
		}
		String content = reply.content() == null ? "" : reply.content();
		insertMessage(conversationId, "assistant", content, toJson(toolCalls), null);
		Map<String, Object> assistantMessage = new LinkedHashMap<>();
		assistantMessage.put("role", "assistant");
		assistantMessage.put("content", content);
		assistantMessage.put("tool_calls", toolCalls);
		llmMessages.add(assistantMessage);
	}

	private Map<String, Object> executeTool(long conversationId, ToolCall call) {
		try {
			return switch (call.name()) {
				case "list_movies" -> listMovies(call.arguments());
				case "list_showtimes" -> listShowtimes(call.arguments());
				case "get_seats" -> getSeats(call.arguments());
				case "prepare_booking" -> prepareBooking(conversationId, call.arguments());
				default -> Map.of("error", "Công cụ không hỗ trợ: " + call.name());
			};
		} catch (ApiException exception) {
			return Map.of("error", exception.getMessage());
		} catch (RuntimeException exception) {
			return Map.of("error", "Không thực hiện được yêu cầu: " + exception.getMessage());
		}
	}

	private Map<String, Object> listMovies(Map<String, Object> arguments) {
		String query = textArg(arguments.get("query"));
		String status = textArg(arguments.get("status"));
		List<Map<String, Object>> movies = movieCatalogService.browse(
				query == null ? "" : query,
				status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT));
		List<Map<String, Object>> compact = new ArrayList<>();
		for (Map<String, Object> movie : movies) {
			if (compact.size() >= 20) {
				break;
			}
			Map<String, Object> item = new LinkedHashMap<>();
			item.put("id", movie.get("id"));
			item.put("title", movie.get("title"));
			item.put("genres", movie.get("genres"));
			item.put("duration_minutes", movie.get("duration_minutes"));
			item.put("status", movie.get("status"));
			item.put("showing_start_date", String.valueOf(movie.get("showing_start_date")));
			item.put("showing_end_date", String.valueOf(movie.get("showing_end_date")));
			Object synopsis = movie.get("synopsis");
			item.put("synopsis", synopsis == null ? "" : truncate(String.valueOf(synopsis), 400));
			compact.add(item);
		}
		return Map.of("movies", compact);
	}

	private Map<String, Object> listShowtimes(Map<String, Object> arguments) {
		Long movieId = longArg(arguments.get("movieId"));
		Long cinemaId = longArg(arguments.get("cinemaId"));
		String dateText = textArg(arguments.get("date"));
		LocalDate date = null;
		if (dateText != null && !dateText.isBlank()) {
			try {
				date = LocalDate.parse(dateText.trim());
			} catch (DateTimeParseException exception) {
				return Map.of("error", "Ngày không hợp lệ, hãy dùng định dạng YYYY-MM-DD");
			}
		}
		List<Map<String, Object>> showtimes = cinemaManagementService.showtimes(
				movieId, cinemaId, date, false);
		List<Map<String, Object>> compact = new ArrayList<>();
		for (Map<String, Object> showtime : showtimes) {
			if (compact.size() >= 30) {
				break;
			}
			Map<String, Object> item = new LinkedHashMap<>();
			item.put("showtimeId", showtime.get("id"));
			item.put("movieId", showtime.get("movie_id"));
			item.put("movie", showtime.get("movie_title"));
			item.put("cinema", showtime.get("cinema_name"));
			item.put("auditorium", showtime.get("auditorium_name"));
			item.put("startsAt", formatVietnamDateTime(showtime.get("starts_at")));
			item.put("regularPriceVnd", showtime.get("regular_price_vnd"));
			item.put("vipPriceVnd", showtime.get("vip_price_vnd"));
			compact.add(item);
		}
		return Map.of("showtimes", compact);
	}

	private Map<String, Object> getSeats(Map<String, Object> arguments) {
		Long showtimeId = longArg(arguments.get("showtimeId"));
		if (showtimeId == null) {
			return Map.of("error", "Thiếu showtimeId");
		}
		Map<String, Object> seatMap = cinemaManagementService.seats(showtimeId);
		List<?> rawSeats = seatMap.get("seats") instanceof List<?> list ? list : List.of();
		List<Map<String, Object>> seats = new ArrayList<>();
		for (Object rawSeat : rawSeats) {
			if (!(rawSeat instanceof Map<?, ?> seat)) {
				continue;
			}
			Map<String, Object> item = new LinkedHashMap<>();
			item.put("seatId", seat.get("seat_id"));
			item.put("seatCode", seat.get("seat_code"));
			item.put("seatType", seat.get("seat_type"));
			item.put("status", seat.get("status"));
			item.put("priceVnd", seat.get("price_vnd"));
			seats.add(item);
		}
		Map<String, Object> result = new LinkedHashMap<>();
		result.put("showtimeId", showtimeId);
		result.put("seatRows", seatMap.get("seat_rows"));
		result.put("seatColumns", seatMap.get("seat_columns"));
		result.put("seats", seats);
		return result;
	}

	private Map<String, Object> prepareBooking(long conversationId, Map<String, Object> arguments) {
		Long showtimeId = longArg(arguments.get("showtimeId"));
		List<Long> seatIds = longListArg(arguments.get("seatIds"));
		if (showtimeId == null || seatIds.isEmpty()) {
			return Map.of("error", "Cần cung cấp showtimeId và seatIds");
		}
		if (seatIds.size() > MAX_SEATS_PER_BOOKING) {
			return Map.of("error", "Mỗi đơn chỉ được giữ tối đa " + MAX_SEATS_PER_BOOKING + " ghế");
		}
		if (new HashSet<>(seatIds).size() != seatIds.size()) {
			return Map.of("error", "Danh sách ghế bị trùng");
		}
		List<Map<String, Object>> showtimeRows = jdbcTemplate.queryForList("""
				SELECT st.id, st.status, st.starts_at, m.title AS movie_title,
					c.name AS cinema_name, a.name AS auditorium_name
				FROM showtimes st
				JOIN movies m ON m.id = st.movie_id
				JOIN auditoriums a ON a.id = st.auditorium_id
				JOIN cinemas c ON c.id = a.cinema_id
				WHERE st.id = ?
				""", showtimeId);
		if (showtimeRows.isEmpty()) {
			return Map.of("error", "Không tìm thấy suất chiếu");
		}
		Map<String, Object> showtime = showtimeRows.getFirst();
		if (!"SCHEDULED".equals(showtime.get("status"))) {
			return Map.of("error", "Suất chiếu không còn nhận đặt vé");
		}
		Object startsAt = showtime.get("starts_at");
		if (startsAt instanceof Timestamp timestamp
				&& !timestamp.toLocalDateTime().isAfter(LocalDateTime.now(ZoneOffset.UTC))) {
			return Map.of("error", "Suất chiếu đã bắt đầu hoặc đã kết thúc");
		}

		Map<String, Object> seatMap = cinemaManagementService.seats(showtimeId);
		List<?> rawSeats = seatMap.get("seats") instanceof List<?> list ? list : List.of();
		Map<Long, Map<?, ?>> seatsById = new LinkedHashMap<>();
		for (Object rawSeat : rawSeats) {
			if (rawSeat instanceof Map<?, ?> seat && seat.get("seat_id") instanceof Number number) {
				seatsById.put(number.longValue(), seat);
			}
		}
		List<String> seatCodes = new ArrayList<>();
		long totalAmount = 0;
		for (Long seatId : seatIds) {
			Map<?, ?> seat = seatsById.get(seatId);
			if (seat == null) {
				return Map.of("error", "Ghế có seatId " + seatId + " không thuộc suất chiếu này");
			}
			String seatCode = String.valueOf(seat.get("seat_code"));
			if (!"AVAILABLE".equals(seat.get("status"))) {
				return Map.of("error", "Ghế " + seatCode + " không còn trống");
			}
			seatCodes.add(seatCode);
			if (seat.get("price_vnd") instanceof Number price) {
				totalAmount += price.longValue();
			}
		}

		jdbcTemplate.update("""
				UPDATE chat_actions SET status = 'CANCELLED'
				WHERE conversation_id = ? AND action_type = 'PREPARE_BOOKING' AND status = 'PENDING'
				""", conversationId);
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("showtimeId", showtimeId);
		payload.put("seatIds", seatIds);
		payload.put("seatCodes", String.join(", ", seatCodes));
		payload.put("movieTitle", String.valueOf(showtime.get("movie_title")));
		payload.put("cinemaName", String.valueOf(showtime.get("cinema_name")));
		payload.put("auditoriumName", String.valueOf(showtime.get("auditorium_name")));
		payload.put("startsAt", formatVietnamDateTime(startsAt));
		payload.put("totalAmountVnd", totalAmount);
		String payloadJson = toJson(payload);
		KeyHolder key = new GeneratedKeyHolder();
		jdbcTemplate.update(connection -> {
			var statement = connection.prepareStatement("""
					INSERT INTO chat_actions (conversation_id, action_type, status, payload)
					VALUES (?, 'PREPARE_BOOKING', 'PENDING', ?)
					""", java.sql.Statement.RETURN_GENERATED_KEYS);
			statement.setLong(1, conversationId);
			statement.setString(2, payloadJson);
			return statement;
		}, key);

		Map<String, Object> result = new LinkedHashMap<>(payload);
		result.put("status", "PENDING_CONFIRMATION");
		result.put("note", "Chưa giữ ghế. Hệ thống sẽ tự hỏi khách xác nhận trước khi giữ ghế.");
		return result;
	}

	private List<Map<String, Object>> toolDefinitions() {
		List<Map<String, Object>> tools = new ArrayList<>();
		tools.add(tool("list_movies",
				"Lấy danh sách phim đang chiếu/sắp chiếu, lọc theo tên hoặc trạng thái.",
				objectSchema(Map.of(
						"query", Map.of("type", "string", "description", "Từ khoá tên phim"),
						"status", Map.of("type", "string", "enum", List.of("NOW_SHOWING", "COMING_SOON"),
								"description", "Trạng thái phim")),
						List.of())));
		tools.add(tool("list_showtimes",
				"Lấy lịch chiếu theo phim, rạp và/hoặc ngày (YYYY-MM-DD).",
				objectSchema(Map.of(
						"movieId", Map.of("type", "integer", "description", "ID phim"),
						"cinemaId", Map.of("type", "integer", "description", "ID rạp"),
						"date", Map.of("type", "string", "description", "Ngày YYYY-MM-DD")),
						List.of())));
		tools.add(tool("get_seats",
				"Lấy sơ đồ ghế và trạng thái ghế của một suất chiếu.",
				objectSchema(Map.of(
						"showtimeId", Map.of("type", "integer", "description", "ID suất chiếu")),
						List.of("showtimeId"))));
		tools.add(tool("prepare_booking",
				"Chuẩn bị giữ ghế cho khách. Chỉ gọi khi khách đã nêu rõ suất chiếu và ghế muốn đặt; bạn phải kiểm tra ghế bằng get_seats trước.",
				objectSchema(Map.of(
						"showtimeId", Map.of("type", "integer", "description", "ID suất chiếu"),
						"seatIds", Map.of("type", "array", "items", Map.of("type", "integer"),
								"description", "Danh sách seatId (tối đa 10)")),
						List.of("showtimeId", "seatIds"))));
		return tools;
	}

	private Map<String, Object> tool(String name, String description, Map<String, Object> parameters) {
		Map<String, Object> function = new LinkedHashMap<>();
		function.put("name", name);
		function.put("description", description);
		function.put("parameters", parameters);
		Map<String, Object> definition = new LinkedHashMap<>();
		definition.put("type", "function");
		definition.put("function", function);
		return definition;
	}

	private Map<String, Object> objectSchema(Map<String, Object> properties, List<String> required) {
		Map<String, Object> schema = new LinkedHashMap<>();
		schema.put("type", "object");
		schema.put("properties", properties);
		if (!required.isEmpty()) {
			schema.put("required", required);
		}
		return schema;
	}

	private List<Map<String, Object>> buildLlmMessages(long conversationId) {
		List<Map<String, Object>> history = jdbcTemplate.queryForList("""
				SELECT role, content FROM chat_messages
				WHERE conversation_id = ? AND role IN ('user', 'assistant') AND content <> ''
				ORDER BY id DESC LIMIT ?
				""", conversationId, maxHistoryMessages);
		Collections.reverse(history);
		List<Map<String, Object>> messages = new ArrayList<>();
		messages.add(Map.of("role", "system", "content", SYSTEM_PROMPT));
		for (Map<String, Object> row : history) {
			Map<String, Object> entry = new LinkedHashMap<>();
			entry.put("role", String.valueOf(row.get("role")));
			entry.put("content", String.valueOf(row.get("content")));
			messages.add(entry);
		}
		return messages;
	}

	private long resolveConversation(long userId, Long conversationId, String firstMessage) {
		if (conversationId != null) {
			List<Long> owned = jdbcTemplate.queryForList("""
					SELECT id FROM chat_conversations WHERE id = ? AND user_id = ?
					""", Long.class, conversationId, userId);
			if (owned.isEmpty()) {
				throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy hội thoại");
			}
			return owned.getFirst();
		}
		String title = truncate(firstMessage, 120);
		KeyHolder key = new GeneratedKeyHolder();
		jdbcTemplate.update(connection -> {
			var statement = connection.prepareStatement(
					"INSERT INTO chat_conversations (user_id, title) VALUES (?, ?)",
					java.sql.Statement.RETURN_GENERATED_KEYS);
			statement.setLong(1, userId);
			statement.setString(2, title);
			return statement;
		}, key);
		Number keyValue = key.getKey();
		if (keyValue == null) {
			throw new IllegalStateException("Không thể tạo hội thoại");
		}
		return keyValue.longValue();
	}

	private void insertMessage(long conversationId, String role, String content, String toolCalls, String toolCallId) {
		jdbcTemplate.update("""
				INSERT INTO chat_messages (conversation_id, role, content, tool_calls, tool_call_id)
				VALUES (?, ?, ?, ?, ?)
				""", conversationId, role, content, toolCalls, toolCallId);
	}

	private PendingAction findPendingAction(long conversationId) {
		List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
				SELECT id, payload FROM chat_actions
				WHERE conversation_id = ? AND action_type = 'PREPARE_BOOKING' AND status = 'PENDING'
				ORDER BY id DESC LIMIT 1
				""", conversationId);
		if (rows.isEmpty()) {
			return null;
		}
		Map<String, Object> row = rows.getFirst();
		long actionId = ((Number) row.get("id")).longValue();
		try {
			Map<String, Object> payload = objectMapper.readValue(
					String.valueOf(row.get("payload")), new TypeReference<>() {
					});
			Long showtimeId = longArg(payload.get("showtimeId"));
			List<Long> seatIds = longListArg(payload.get("seatIds"));
			if (showtimeId == null || seatIds.isEmpty()) {
				updateActionStatus(actionId, "CANCELLED", null);
				return null;
			}
			return new PendingAction(
					actionId,
					showtimeId,
					seatIds,
					String.valueOf(payload.getOrDefault("seatCodes", "")),
					String.valueOf(payload.getOrDefault("movieTitle", "")),
					String.valueOf(payload.getOrDefault("cinemaName", "")),
					String.valueOf(payload.getOrDefault("auditoriumName", "")),
					String.valueOf(payload.getOrDefault("startsAt", "")),
					payload.get("totalAmountVnd") instanceof Number total ? total.longValue() : 0L);
		} catch (RuntimeException exception) {
			updateActionStatus(actionId, "CANCELLED", null);
			return null;
		}
	}

	private void updateActionStatus(long actionId, String status, Long bookingId) {
		jdbcTemplate.update("UPDATE chat_actions SET status = ?, booking_id = ? WHERE id = ?",
				status, bookingId, actionId);
	}

	private static String normalizeText(String value) {
		String lower = value.toLowerCase(Locale.ROOT).trim();
		return Normalizer.normalize(lower, Normalizer.Form.NFD)
				.replaceAll("\\p{M}", "")
				.replace('đ', 'd');
	}

	private static String textArg(Object value) {
		if (value == null) {
			return null;
		}
		String text = String.valueOf(value).trim();
		return text.isEmpty() ? null : text;
	}

	private static Long longArg(Object value) {
		if (value instanceof Number number) {
			return number.longValue();
		}
		if (value instanceof String text && !text.isBlank()) {
			try {
				return Long.parseLong(text.trim());
			} catch (NumberFormatException ignored) {
				return null;
			}
		}
		return null;
	}

	private static List<Long> longListArg(Object value) {
		List<Long> result = new ArrayList<>();
		if (value instanceof List<?> list) {
			for (Object item : list) {
				Long parsed = longArg(item);
				if (parsed != null) {
					result.add(parsed);
				}
			}
		}
		return result;
	}

	private String toJson(Object value) {
		try {
			return objectMapper.writeValueAsString(value);
		} catch (JacksonException exception) {
			throw new IllegalStateException("Không thể tạo dữ liệu JSON", exception);
		}
	}

	private static String formatVietnamDateTime(Object value) {
		LocalDateTime utc = null;
		if (value instanceof Timestamp timestamp) {
			utc = timestamp.toLocalDateTime();
		} else if (value instanceof LocalDateTime dateTime) {
			utc = dateTime;
		}
		if (utc == null) {
			return value == null ? "" : String.valueOf(value);
		}
		return utc.plusHours(7).format(DISPLAY_TIME);
	}

	private static String formatMoney(long amount) {
		return String.format(Locale.ROOT, "%,d VND", amount).replace(',', '.');
	}

	private static String truncate(String value, int maxLength) {
		if (value == null) {
			return "";
		}
		return value.length() <= maxLength ? value : value.substring(0, maxLength);
	}

	private record PendingAction(
			long id,
			long showtimeId,
			List<Long> seatIds,
			String seatCodes,
			String movieTitle,
			String cinemaName,
			String auditoriumName,
			String startsAt,
			long totalAmountVnd) {
	}
}
