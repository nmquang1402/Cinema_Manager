package com.cinema.management.chat;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.cinema.management.booking.customer.CustomerBookingService;
import com.cinema.management.chat.ChatDtos.ChatRequest;
import com.cinema.management.chat.ChatDtos.ChatResponse;
import com.cinema.management.chat.ChatLlmClient.Reply;
import com.cinema.management.chat.ChatLlmClient.ToolCall;
import com.cinema.management.chat.store.ChatConversationStore;
import com.cinema.management.chat.store.ChatConversationStore.PendingAction;
import com.cinema.management.chat.support.ChatSupport;
import com.cinema.management.chat.tool.ChatToolService;
import com.cinema.management.common.ApiException;
import com.cinema.management.common.CinemaDtos.BookingRequest;

@Service
public class ChatService {

	private static final int MAX_TOOL_STEPS = 4;
	private static final Pattern CANCEL_PATTERN = Pattern.compile("\\b(khong|huy|thoi|dung|cancel)\\b");
	private static final Pattern CONFIRM_PATTERN = Pattern.compile(
			"xac nhan|dong y|\\bok\\b|\\boke\\b|\\byes\\b|\\bvang\\b|giu ghe|dat di|chot|dat luon|\\bco\\b");

	private static final String SYSTEM_PROMPT = """
			Bạn là trợ lý đặt vé của NMQ Cinema. Luôn trả lời bằng tiếng Việt, ngắn gọn, thân thiện.
			Chỉ dùng dữ liệu thật từ các công cụ (tools); không bịa tên phim, giờ chiếu, giá vé hay tình trạng ghế.
			Khi khách cần tư vấn: dùng list_movies, list_showtimes, get_seats để lấy dữ liệu thực tế.
			Khi khách muốn đặt vé: xác định đúng showtimeId và seatIds (số seatId, không phải mã ghế), kiểm tra ghế trống bằng get_seats rồi gọi prepare_booking.
			Sau khi prepare_booking trả về PENDING_CONFIRMATION, chỉ hỏi khách xác nhận; TUYỆT ĐỐI không nói đã đặt vé thành công.
			Hệ thống sẽ tự động hỏi xác nhận và tạo đơn khi khách trả lời xác nhận. Mỗi đơn tối đa 10 ghế.
			Thời gian trong dữ liệu công cụ đã được đổi sang giờ Việt Nam.
			""";

	private final ChatLlmClient llmClient;
	private final CustomerBookingService customerBookingService;
	private final ChatConversationStore conversationStore;
	private final ChatToolService chatToolService;
	private final int maxHistoryMessages;

	public ChatService(
			ChatLlmClient llmClient,
			CustomerBookingService customerBookingService,
			ChatConversationStore conversationStore,
			ChatToolService chatToolService,
			@Value("${app.chat.max-history-messages:10}") int maxHistoryMessages) {
		this.llmClient = llmClient;
		this.customerBookingService = customerBookingService;
		this.conversationStore = conversationStore;
		this.chatToolService = chatToolService;
		this.maxHistoryMessages = Math.max(2, maxHistoryMessages);
	}

	public ChatResponse sendMessage(long userId, ChatRequest request) {
		String message = request.message().trim();
		long conversationId = conversationStore.resolveConversation(userId, request.conversationId(), message);
		conversationStore.insertMessage(conversationId, "user", message, null, null);
		conversationStore.touchConversation(conversationId);

		PendingAction pending = conversationStore.findPendingAction(conversationId);
		if (pending != null) {
			String normalized = normalizeText(message);
			if (CANCEL_PATTERN.matcher(normalized).find()) {
				conversationStore.updateActionStatus(pending.id(), "CANCELLED", null);
				String reply = "Đã hủy yêu cầu giữ ghế " + pending.seatCodes() + ". "
						+ "Bạn muốn chọn ghế hoặc suất chiếu khác không?";
				conversationStore.insertMessage(conversationId, "assistant", reply, null, null);
				return new ChatResponse(conversationId, reply, null);
			}
			if (CONFIRM_PATTERN.matcher(normalized).find()) {
				return confirmPendingBooking(userId, conversationId, pending);
			}
			conversationStore.updateActionStatus(pending.id(), "CANCELLED", null);
		}

		List<Map<String, Object>> llmMessages = buildLlmMessages(conversationId);
		List<Map<String, Object>> tools = chatToolService.toolDefinitions();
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
				String resultJson = ChatSupport.toJson(toolResult);
				conversationStore.insertMessage(conversationId, "tool", resultJson, null, call.name());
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
		PendingAction pendingAfter = conversationStore.findPendingAction(conversationId);
		if (pendingAfter != null) {
			reply = reply + "\n\nBạn có xác nhận giữ ghế " + pendingAfter.seatCodes() + " cho phim \""
					+ pendingAfter.movieTitle() + "\" (" + pendingAfter.cinemaName() + " - "
					+ pendingAfter.auditoriumName() + ", suất " + pendingAfter.startsAt() + ") không? "
					+ "Trả lời \"xác nhận\" để giữ ghế hoặc \"hủy\" để bỏ.";
		}
		conversationStore.insertMessage(conversationId, "assistant", reply, null, null);
		return new ChatResponse(conversationId, reply, null);
	}

	private ChatResponse confirmPendingBooking(long userId, long conversationId, PendingAction pending) {
		try {
			Map<String, Object> booking = customerBookingService.createBooking(
					userId, new BookingRequest(pending.showtimeId(), pending.seatIds()));
			Object bookingId = booking.get("id");
			long storedBookingId = bookingId instanceof Number number ? number.longValue() : 0L;
			conversationStore.updateActionStatus(pending.id(), "SUCCESS", storedBookingId == 0L ? null : storedBookingId);
			String reply = "Đã giữ ghế thành công! Mã đơn " + booking.get("booking_code") + " cho phim \""
					+ pending.movieTitle() + "\" - ghế " + pending.seatCodes() + " ("
					+ pending.cinemaName() + " - " + pending.auditoriumName() + ", suất "
					+ pending.startsAt() + "). Tổng tiền " + formatMoney(pending.totalAmountVnd()) + ". "
					+ "Vui lòng vào mục \"Đơn đặt vé\" để chọn phương thức thanh toán trong vòng 10 phút (hết hạn giữ ghế lúc "
					+ ChatSupport.formatVietnamDateTime(booking.get("expires_at")) + ").";
			conversationStore.insertMessage(conversationId, "assistant", reply, null, null);
			return new ChatResponse(conversationId, reply, booking);
		} catch (ApiException exception) {
			conversationStore.updateActionStatus(pending.id(), "FAILED", null);
			String reply = "Không thể giữ ghế: " + exception.getMessage()
					+ ". Bạn chọn ghế khác giúp tôi nhé.";
			conversationStore.insertMessage(conversationId, "assistant", reply, null, null);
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
		conversationStore.insertMessage(conversationId, "assistant", content, ChatSupport.toJson(toolCalls), null);
		Map<String, Object> assistantMessage = new LinkedHashMap<>();
		assistantMessage.put("role", "assistant");
		assistantMessage.put("content", content);
		assistantMessage.put("tool_calls", toolCalls);
		llmMessages.add(assistantMessage);
	}

	private Map<String, Object> executeTool(long conversationId, ToolCall call) {
		return chatToolService.executeTool(conversationId, call);
	}

	private List<Map<String, Object>> buildLlmMessages(long conversationId) {
		List<Map<String, Object>> history = conversationStore.recentMessages(conversationId, maxHistoryMessages);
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

	private static String normalizeText(String value) {
		String lower = value.toLowerCase(Locale.ROOT).trim();
		return Normalizer.normalize(lower, Normalizer.Form.NFD)
				.replaceAll("\\p{M}", "")
				.replace('đ', 'd');
	}

	private static String formatMoney(long amount) {
		return String.format(Locale.ROOT, "%,d VND", amount).replace(',', '.');
	}
}
