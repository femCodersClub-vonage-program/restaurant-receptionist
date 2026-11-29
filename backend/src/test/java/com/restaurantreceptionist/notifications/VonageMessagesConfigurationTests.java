package com.restaurantreceptionist.notifications;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.StandardEnvironment;

class VonageMessagesConfigurationTests {

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
		.withInitializer(context -> context.getEnvironment().getPropertySources()
			.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME))
		.withInitializer(new ConfigDataApplicationContextInitializer())
		.withUserConfiguration(VonageMessagesConfiguration.class);

	@Test
	void keepsApplicationAvailableButDoesNotSendWhenMessagesAreDisabled() {
		contextRunner.withPropertyValues("vonage.messages.enabled=false").run(context -> {
			assertThat(context).hasSingleBean(NotificationMessageSender.class);
			var result = context.getBean(NotificationMessageSender.class).send(
				new NotificationMessageRequest(
					UUID.fromString("00000000-0000-0000-0000-000000000033"),
					"+34600000000",
					"Fictional confirmation"));

			assertThat(result).isEqualTo(new NotificationMessageResult.RequestFailed(
				NotificationFailureReason.PROVIDER_UNAVAILABLE));
		});
	}

	@Test
	void requiresApplicationIdWhenMessagesAreEnabled() {
		contextRunner.withPropertyValues(
			"vonage.messages.enabled=true",
			"VONAGE_APPLICATION_ID=",
			"VONAGE_PRIVATE_KEY_PATH=",
			"VONAGE_SMS_FROM=").run(context -> {
				assertThat(context).hasFailed();
				assertThat(context.getStartupFailure())
					.hasRootCauseInstanceOf(IllegalStateException.class)
					.hasRootCauseMessage("Vonage Messages requires VONAGE_APPLICATION_ID");
			});
	}
}
