package com.cinema.management.chat;

import java.util.List;
import java.util.Map;

public interface ChatLlmClient {

	Reply chat(List<Map<String, Object>> messages, List<Map<String, Object>> tools);

	record Reply(String content, List<ToolCall> toolCalls) {
	}

	record ToolCall(String name, Map<String, Object> arguments) {
	}
}
