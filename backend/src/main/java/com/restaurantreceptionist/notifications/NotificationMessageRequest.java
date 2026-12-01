package com.restaurantreceptionist.notifications;

import java.util.Objects;
import java.util.UUID;

public record NotificationMessageRequest(UUID notificationId, String recipient, String text) {

	private static final int MAX_TEXT_LENGTH = 1000;

	public NotificationMessageRequest {
		Objects.requireNonNull(notificationId, "notificationId must not be null");
		validate(recipient, text);
	}

	static void validate(String recipient, String text) {
		if (recipient == null || !recipient.matches("\\+[1-9]\\d{1,14}")) {
			throw new IllegalArgumentException("recipient must be an E.164 number with a leading plus");
		}
		if (text == null || text.isBlank()) {
			throw new IllegalArgumentException("text must not be blank");
		}
		if (text.length() > MAX_TEXT_LENGTH) {
			throw new IllegalArgumentException("text must not exceed 1000 characters");
		}
	}

	@Override
	public String toString() {
		return "NotificationMessageRequest[notificationId=" + notificationId
			+ ", recipient=[REDACTED], text=[REDACTED]]";
	}
}
