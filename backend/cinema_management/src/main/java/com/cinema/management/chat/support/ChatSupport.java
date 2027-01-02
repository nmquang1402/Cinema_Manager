package com.cinema.management.chat.support;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

public final class ChatSupport {

	private static final ObjectMapper MAPPER = new ObjectMapper();
	private static final DateTimeFormatter DISPLAY_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

	private ChatSupport() {
	}

	public static String textArg(Object value) {
		if (value == null) {
			return null;
		}
		String text = String.valueOf(value).trim();
		return text.isEmpty() ? null : text;
	}

	public static Long longArg(Object value) {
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

	public static List<Long> longListArg(Object value) {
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

	public static String toJson(Object value) {
		try {
			return MAPPER.writeValueAsString(value);
		} catch (JacksonException exception) {
			throw new IllegalStateException("Không thể tạo dữ liệu JSON", exception);
		}
	}

	public static String formatVietnamDateTime(Object value) {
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

	public static String truncate(String value, int maxLength) {
		if (value == null) {
			return "";
		}
		return value.length() <= maxLength ? value : value.substring(0, maxLength);
	}
}
