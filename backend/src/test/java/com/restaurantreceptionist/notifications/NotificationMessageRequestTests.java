package com.restaurantreceptionist.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class NotificationMessageRequestTests {

	private static final UUID NOTIFICATION_ID =
		UUID.fromString("00000000-0000-0000-0000-000000000033");

	@Test
	void doesNotExposeRecipientOrTextInToString() {
		var request = new NotificationMessageRequest(
			NOTIFICATION_ID,
			"+34600000000",
			"Fictional reservation confirmation");

		assertThat(request.toString())
			.contains("00000000-0000-0000-0000-000000000033")
			.doesNotContain("+34600000000")
			.doesNotContain("Fictional reservation confirmation");
	}

	@Test
	void acceptsTextAtTheMessagesApiLimit() {
		var request = new NotificationMessageRequest(NOTIFICATION_ID, "+34600000000", "x".repeat(1000));

		assertThat(request.text()).hasSize(1000);
	}

	@Test
	void rejectsTextLongerThanTheMessagesApiLimit() {
		assertThatThrownBy(() ->
			new NotificationMessageRequest(NOTIFICATION_ID, "+34600000000", "x".repeat(1001)))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("text must not exceed 1000 characters");
	}

	@Test
	void rejectsRecipientThatIsNotE164() {
		assertThatThrownBy(() ->
			new NotificationMessageRequest(NOTIFICATION_ID, "0034600000000", "Fictional confirmation"))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("recipient must be an E.164 number with a leading plus");
	}
}
