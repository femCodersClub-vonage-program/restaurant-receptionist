package com.restaurantreceptionist.notifications;

import static org.assertj.core.api.Assertions.assertThat;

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
	void doesNotProvideAMessageSenderWhenMessagesAreDisabled() {
		contextRunner.withPropertyValues("vonage.messages.enabled=false").run(context -> {
			assertThat(context).doesNotHaveBean(NotificationMessageSender.class);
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
