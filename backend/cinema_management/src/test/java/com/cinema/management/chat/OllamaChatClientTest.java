package com.cinema.management.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.cinema.management.common.ApiException;

import tools.jackson.databind.ObjectMapper;

class OllamaChatClientTest {

	private MockRestServiceServer mockServer;
	private RestClient.Builder builder;

	@BeforeEach
	void setUp() {
		builder = RestClient.builder();
		mockServer = MockRestServiceServer.bindTo(builder).build();
	}

	@Test
	void parsesAssistantContentAndToolCallsFromOllamaResponse() {
		mockServer.expect(requestTo("https://ollama.example/api/chat"))
				.andRespond(withSuccess("""
						{"message":{"role":"assistant","content":"Để tôi kiểm tra.","tool_calls":[
							{"function":{"name":"list_showtimes","arguments":{"movieId":7}}}
						]}}
						""", MediaType.APPLICATION_JSON));
		OllamaChatClient client = new OllamaChatClient(builder, new ObjectMapper(),
				"https://ollama.example/", "qwen2.5:3b");

		ChatLlmClient.Reply reply = client.chat(
				List.of(Map.of("role", "user", "content", "Lịch chiếu?")),
				List.of(Map.of("type", "function")));

		assertEquals("Để tôi kiểm tra.", reply.content());
		assertEquals(1, reply.toolCalls().size());
		assertEquals("list_showtimes", reply.toolCalls().getFirst().name());
		assertEquals(7, ((Number) reply.toolCalls().getFirst().arguments().get("movieId")).intValue());
		mockServer.verify();
	}

	@Test
	void parsesToolArgumentsDeliveredAsJsonString() {
		mockServer.expect(requestTo("https://ollama.example/api/chat"))
				.andRespond(withSuccess("""
						{"message":{"role":"assistant","content":"","tool_calls":[
							{"function":{"name":"get_seats","arguments":"{\\"showtimeId\\":12}"}}
						]}}
						""", MediaType.APPLICATION_JSON));
		OllamaChatClient client = new OllamaChatClient(builder, new ObjectMapper(),
				"https://ollama.example", "qwen2.5:3b");

		ChatLlmClient.Reply reply = client.chat(List.of(Map.of("role", "user", "content", "Ghế?")), List.of());

		assertEquals(12, ((Number) reply.toolCalls().getFirst().arguments().get("showtimeId")).intValue());
		mockServer.verify();
	}

	@Test
	void failsWithServiceUnavailableWhenOllamaUrlIsMissing() {
		OllamaChatClient client = new OllamaChatClient(builder, new ObjectMapper(), "", "qwen2.5:3b");

		ApiException exception = assertThrows(ApiException.class,
				() -> client.chat(List.of(), List.of()));

		assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatus());
	}

	@Test
	void failsWithBadGatewayWhenOllamaIsUnreachable() {
		mockServer.expect(requestTo("https://ollama.example/api/chat"))
				.andRespond(withServerError());
		OllamaChatClient client = new OllamaChatClient(builder, new ObjectMapper(),
				"https://ollama.example", "qwen2.5:3b");

		ApiException exception = assertThrows(ApiException.class,
				() -> client.chat(List.of(), List.of()));

		assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatus());
	}
}
