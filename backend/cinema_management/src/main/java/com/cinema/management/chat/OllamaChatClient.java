package com.cinema.management.chat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.cinema.management.common.ApiException;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Component
public class OllamaChatClient implements ChatLlmClient {

	private final RestClient restClient;
	private final ObjectMapper objectMapper;
	private final String baseUrl;
	private final String model;

	public OllamaChatClient(
			RestClient.Builder restClientBuilder,
			ObjectMapper objectMapper,
			@Value("${app.chat.ollama-base-url:}") String baseUrl,
			@Value("${app.chat.model:qwen2.5:3b}") String model) {
		this.restClient = restClientBuilder.build();
		this.objectMapper = objectMapper;
		this.baseUrl = baseUrl == null ? "" : baseUrl.trim().replaceAll("/+$", "");
		this.model = model == null || model.isBlank() ? "qwen2.5:3b" : model.trim();
	}

	@Override
	public Reply chat(List<Map<String, Object>> messages, List<Map<String, Object>> tools) {
		if (baseUrl.isBlank()) {
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
					"Trợ lý AI chưa được cấu hình. Vui lòng đặt OLLAMA_BASE_URL và OLLAMA_MODEL.");
		}
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("model", model);
		body.put("messages", messages);
		body.put("stream", false);
		if (tools != null && !tools.isEmpty()) {
			body.put("tools", tools);
		}
		body.put("options", Map.of("num_ctx", 8192));
		try {
			Map<String, Object> response = restClient.post()
					.uri(baseUrl + "/api/chat")
					.contentType(MediaType.APPLICATION_JSON)
					.body(body)
					.retrieve()
					.body(new ParameterizedTypeReference<>() {
					});
			if (response == null) {
				throw new ApiException(HttpStatus.BAD_GATEWAY, "Ollama trả về phản hồi rỗng");
			}
			return parseReply(response);
		} catch (RestClientException exception) {
			throw new ApiException(HttpStatus.BAD_GATEWAY,
					"Không thể kết nối tới trợ lý AI. Vui lòng thử lại sau.");
		}
	}

	private Reply parseReply(Map<String, Object> response) {
		Object rawMessage = response.get("message");
		if (!(rawMessage instanceof Map<?, ?> message)) {
			return new Reply("", List.of());
		}
		String content = message.get("content") instanceof String text ? text : "";
		List<ToolCall> toolCalls = new ArrayList<>();
		Object rawCalls = message.get("tool_calls");
		if (rawCalls instanceof List<?> calls) {
			for (Object rawCall : calls) {
				if (!(rawCall instanceof Map<?, ?> callMap)) {
					continue;
				}
				Object rawFunction = callMap.get("function");
				if (!(rawFunction instanceof Map<?, ?> function)) {
					continue;
				}
				Object rawName = function.get("name");
				if (!(rawName instanceof String name) || name.isBlank()) {
					continue;
				}
				toolCalls.add(new ToolCall(name, parseArguments(function.get("arguments"))));
			}
		}
		return new Reply(content, toolCalls);
	}

	private Map<String, Object> parseArguments(Object rawArguments) {
		if (rawArguments instanceof Map<?, ?> map) {
			Map<String, Object> arguments = new LinkedHashMap<>();
			map.forEach((key, value) -> arguments.put(String.valueOf(key), value));
			return arguments;
		}
		if (rawArguments instanceof String text && !text.isBlank()) {
			try {
				return objectMapper.readValue(text, new TypeReference<>() {
				});
			} catch (JacksonException ignored) {
				return Map.of();
			}
		}
		return Map.of();
	}
}
