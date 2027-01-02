package com.cinema.management.chat.tool;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;

import com.cinema.management.catalog.MovieCatalogService;
import com.cinema.management.chat.ChatLlmClient.ToolCall;
import com.cinema.management.chat.support.ChatSupport;
import com.cinema.management.cinema.showtime.SeatMapService;
import com.cinema.management.cinema.showtime.ShowtimeService;
import com.cinema.management.common.ApiException;

@Service
public class ChatToolService {

	private static final int MAX_SEATS_PER_BOOKING = 10;

	private final JdbcTemplate jdbcTemplate;
	private final MovieCatalogService movieCatalogService;
	private final ShowtimeService showtimeService;
	private final SeatMapService seatMapService;

	public ChatToolService(
			JdbcTemplate jdbcTemplate,
			MovieCatalogService movieCatalogService,
			ShowtimeService showtimeService,
			SeatMapService seatMapService) {
		this.jdbcTemplate = jdbcTemplate;
		this.movieCatalogService = movieCatalogService;
		this.showtimeService = showtimeService;
		this.seatMapService = seatMapService;
	}

	public Map<String, Object> executeTool(long conversationId, ToolCall call) {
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
		String query = ChatSupport.textArg(arguments.get("query"));
		String status = ChatSupport.textArg(arguments.get("status"));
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
			item.put("synopsis", synopsis == null ? "" : ChatSupport.truncate(String.valueOf(synopsis), 400));
			compact.add(item);
		}
		return Map.of("movies", compact);
	}

	private Map<String, Object> listShowtimes(Map<String, Object> arguments) {
		Long movieId = ChatSupport.longArg(arguments.get("movieId"));
		Long cinemaId = ChatSupport.longArg(arguments.get("cinemaId"));
		String dateText = ChatSupport.textArg(arguments.get("date"));
		LocalDate date = null;
		if (dateText != null && !dateText.isBlank()) {
			try {
				date = LocalDate.parse(dateText.trim());
			} catch (DateTimeParseException exception) {
				return Map.of("error", "Ngày không hợp lệ, hãy dùng định dạng YYYY-MM-DD");
			}
		}
		List<Map<String, Object>> showtimes = showtimeService.showtimes(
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
			item.put("startsAt", ChatSupport.formatVietnamDateTime(showtime.get("starts_at")));
			item.put("regularPriceVnd", showtime.get("regular_price_vnd"));
			item.put("vipPriceVnd", showtime.get("vip_price_vnd"));
			compact.add(item);
		}
		return Map.of("showtimes", compact);
	}

	private Map<String, Object> getSeats(Map<String, Object> arguments) {
		Long showtimeId = ChatSupport.longArg(arguments.get("showtimeId"));
		if (showtimeId == null) {
			return Map.of("error", "Thiếu showtimeId");
		}
		Map<String, Object> seatMap = seatMapService.seats(showtimeId);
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
		Long showtimeId = ChatSupport.longArg(arguments.get("showtimeId"));
		List<Long> seatIds = ChatSupport.longListArg(arguments.get("seatIds"));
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

		Map<String, Object> seatMap = seatMapService.seats(showtimeId);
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
		payload.put("startsAt", ChatSupport.formatVietnamDateTime(startsAt));
		payload.put("totalAmountVnd", totalAmount);
		String payloadJson = ChatSupport.toJson(payload);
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

	public List<Map<String, Object>> toolDefinitions() {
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
}
