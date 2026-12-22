package com.cinema.management.chat;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.cinema.management.chat.ChatDtos.ChatRequest;
import com.cinema.management.chat.ChatDtos.ChatResponse;
import com.cinema.management.user.AppUser;

import jakarta.validation.Valid;

@RestController
public class ChatController {

	private final ChatService chatService;

	public ChatController(ChatService chatService) {
		this.chatService = chatService;
	}

	@PostMapping("/api/customer/chat")
	public ChatResponse sendMessage(
			@AuthenticationPrincipal AppUser user,
			@Valid @RequestBody ChatRequest request) {
		return chatService.sendMessage(user.getId(), request);
	}
}
