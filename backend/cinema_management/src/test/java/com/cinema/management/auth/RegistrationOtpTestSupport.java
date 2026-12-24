package com.cinema.management.auth;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

public final class RegistrationOtpTestSupport {

	private static final Pattern OTP_PATTERN = Pattern.compile("Development registration OTP: (\\d{6})");

	private RegistrationOtpTestSupport() {
	}

	@FunctionalInterface
	public interface ThrowingRunnable {
		void run() throws Exception;
	}

	public static String captureOtp(ThrowingRunnable action) throws Exception {
		Logger logger = (Logger) LoggerFactory.getLogger(RegistrationService.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		try {
			action.run();
		} finally {
			logger.detachAppender(appender);
		}
		String otp = null;
		for (ILoggingEvent event : appender.list) {
			Matcher matcher = OTP_PATTERN.matcher(event.getFormattedMessage());
			if (matcher.find()) {
				otp = matcher.group(1);
			}
		}
		if (otp == null) {
			throw new AssertionError("Không tìm thấy OTP đăng ký trong log");
		}
		return otp;
	}
}
