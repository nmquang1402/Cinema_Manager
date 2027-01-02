package com.cinema.management.booking.payment.provider;

import java.net.URI;
import java.util.Map;

import org.springframework.http.HttpStatus;

import com.cinema.management.common.ApiException;

public final class PaymentResponseNormalizer {

	private PaymentResponseNormalizer() {
	}

	static Map<String, Object> normalize(
			String qrValue, String imageValue, String checkoutValue, String provider) {
		String checkoutUrl = isPaymentUrl(checkoutValue) ? checkoutValue.trim() : "";
		String qrImageUrl = isImageUrl(imageValue) ? imageValue.trim() : "";
		String qrPayload = "";

		if (isImageData(qrValue)) {
			qrImageUrl = qrValue.trim();
		} else if (!isHtmlDocument(qrValue)) {
			qrPayload = qrValue.trim();
		}
		if (qrPayload.isBlank() && qrImageUrl.isBlank() && !checkoutUrl.isBlank()) {
			qrPayload = checkoutUrl;
		}
		if (qrPayload.isBlank() && qrImageUrl.isBlank()) {
			throw new ApiException(HttpStatus.BAD_GATEWAY,
					provider + " không trả về mã QR hoặc đường dẫn thanh toán hợp lệ");
		}
		return Map.of(
				"qrPayload", qrPayload,
				"qrImageUrl", qrImageUrl,
				"checkoutUrl", checkoutUrl);
	}

	private static boolean isHtmlDocument(String value) {
		String trimmed = value == null ? "" : value.stripLeading();
		return trimmed.startsWith("<") && trimmed.indexOf('>') > 1;
	}

	private static boolean isPaymentUrl(String value) {
		if (value == null || value.isBlank() || isHtmlDocument(value)) {
			return false;
		}
		try {
			URI uri = URI.create(value.trim());
			String scheme = uri.getScheme();
			return scheme != null
					&& java.util.Set.of("http", "https", "momo", "zalopay")
							.contains(scheme.toLowerCase(java.util.Locale.ROOT))
					&& !uri.getSchemeSpecificPart().isBlank();
		} catch (IllegalArgumentException exception) {
			return false;
		}
	}

	private static boolean isImageUrl(String value) {
		if (value == null || value.isBlank()) {
			return false;
		}
		if (isImageData(value)) {
			return true;
		}
		try {
			URI uri = URI.create(value.trim());
			return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
					&& uri.getHost() != null;
		} catch (IllegalArgumentException exception) {
			return false;
		}
	}

	private static boolean isImageData(String value) {
		return value != null && value.startsWith("data:image/");
	}

	static String firstText(Object first, Object second) {
		String value = text(first);
		return value.isBlank() ? text(second) : value;
	}

	static String text(Object value) {
		return value == null ? "" : value.toString();
	}

	static long number(Object value) {
		if (value instanceof Number number) {
			return number.longValue();
		}
		try {
			return Long.parseLong(text(value));
		} catch (NumberFormatException exception) {
			return Long.MIN_VALUE;
		}
	}
}
