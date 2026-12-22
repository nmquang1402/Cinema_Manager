package com.cinema.management.chat;

import java.util.Map;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class ChatDtos {

	private ChatDtos() {
	}

	public record ChatRequest(
			Long conversationId,
			@NotBlank(message = "Vui lòng nhập tin nhắn")
			@Size(max = 2000, message = "Tin nhắn tối đa 2000 ký tự")
			String message) {
	}

	public record ChatResponse(long conversationId, String reply, Map<String, Object> booking) {
	}
}
