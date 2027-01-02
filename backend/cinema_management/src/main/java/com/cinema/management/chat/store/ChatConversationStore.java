package com.cinema.management.chat.store;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;

import com.cinema.management.chat.support.ChatSupport;
import com.cinema.management.common.ApiException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
public class ChatConversationStore {

	private final JdbcTemplate jdbcTemplate;
	private final ObjectMapper objectMapper;

	public ChatConversationStore(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
		this.jdbcTemplate = jdbcTemplate;
		this.objectMapper = objectMapper;
	}

	public long resolveConversation(long userId, Long conversationId, String firstMessage) {
		if (conversationId != null) {
			List<Long> owned = jdbcTemplate.queryForList("""
					SELECT id FROM chat_conversations WHERE id = ? AND user_id = ?
					""", Long.class, conversationId, userId);
			if (owned.isEmpty()) {
				throw new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy hội thoại");
			}
			return owned.getFirst();
		}
		String title = ChatSupport.truncate(firstMessage, 120);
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

	public void touchConversation(long conversationId) {
		jdbcTemplate.update("UPDATE chat_conversations SET updated_at = CURRENT_TIMESTAMP WHERE id = ?",
				conversationId);
	}

	public void insertMessage(long conversationId, String role, String content, String toolCalls, String toolCallId) {
		jdbcTemplate.update("""
				INSERT INTO chat_messages (conversation_id, role, content, tool_calls, tool_call_id)
				VALUES (?, ?, ?, ?, ?)
				""", conversationId, role, content, toolCalls, toolCallId);
	}

	public List<Map<String, Object>> recentMessages(long conversationId, int limit) {
		List<Map<String, Object>> history = jdbcTemplate.queryForList("""
				SELECT role, content FROM chat_messages
				WHERE conversation_id = ? AND role IN ('user', 'assistant') AND content <> ''
				ORDER BY id DESC LIMIT ?
				""", conversationId, limit);
		Collections.reverse(history);
		return history;
	}

	public PendingAction findPendingAction(long conversationId) {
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
			Long showtimeId = ChatSupport.longArg(payload.get("showtimeId"));
			List<Long> seatIds = ChatSupport.longListArg(payload.get("seatIds"));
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

	public void updateActionStatus(long actionId, String status, Long bookingId) {
		jdbcTemplate.update("UPDATE chat_actions SET status = ?, booking_id = ? WHERE id = ?",
				status, bookingId, actionId);
	}

	public record PendingAction(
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
