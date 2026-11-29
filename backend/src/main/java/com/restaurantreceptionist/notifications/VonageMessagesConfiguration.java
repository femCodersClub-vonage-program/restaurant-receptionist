package com.restaurantreceptionist.notifications;

import java.nio.file.Path;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import com.vonage.client.VonageClient;

@Configuration(proxyBeanMethods = false)
class VonageMessagesConfiguration {

	@Bean
	NotificationMessageSender notificationMessageSender(Environment environment) {
		if (!environment.getProperty("vonage.messages.enabled", Boolean.class, false)) {
			return request -> new NotificationMessageResult.RequestFailed(
				NotificationFailureReason.PROVIDER_UNAVAILABLE);
		}

		String applicationId = requiredSetting(
			environment, "vonage.messages.application-id", "VONAGE_APPLICATION_ID");
		String privateKeyPath = requiredSetting(
			environment, "vonage.messages.private-key-path", "VONAGE_PRIVATE_KEY_PATH");
		String sender = requiredSetting(environment, "vonage.messages.sender", "VONAGE_SMS_FROM");

		var client = VonageClient.builder()
			.applicationId(applicationId)
			.privateKeyPath(Path.of(privateKeyPath))
			.build();
		return new VonageMessagesSender(client.getMessagesClient(), sender);
	}

	private static String requiredSetting(Environment environment, String property, String variable) {
		String value = environment.getProperty(property);
		if (value == null || value.isBlank()) {
			throw new IllegalStateException("Vonage Messages requires " + variable);
		}
		return value;
	}
}
