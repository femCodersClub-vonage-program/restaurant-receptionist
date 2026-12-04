package com.restaurantreceptionist.notifications;

import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.UnknownHostException;
import java.util.Objects;

import com.vonage.client.VonageApiResponseException;
import com.vonage.client.VonageClientException;
import com.vonage.client.messages.MessageRequest;
import com.vonage.client.messages.MessageResponse;
import com.vonage.client.messages.MessagesClient;
import com.vonage.client.messages.sms.SmsTextRequest;

public class VonageMessagesSender implements NotificationMessageSender {

	private final MessagesClient messagesClient;
	private final String sender;

	public VonageMessagesSender(MessagesClient messagesClient, String sender) {
		this.messagesClient = Objects.requireNonNull(messagesClient, "messagesClient must not be null");
		if (sender == null || sender.isBlank()) {
			throw new IllegalArgumentException("sender must not be blank");
		}
		this.sender = toVonageSender(sender);
	}

	@Override
	public NotificationMessageResult send(NotificationMessageRequest message) {
		Objects.requireNonNull(message, "message must not be null");
		MessageRequest request = SmsTextRequest.builder()
			.from(sender)
			.to(toVonageRecipient(message.recipient()))
			.text(message.text())
			.clientRef(message.notificationId().toString())
			.build();

		try {
			MessageResponse response;
			synchronized (messagesClient) {
				response = messagesClient.sendMessage(request);
			}
			return response == null || response.getMessageUuid() == null
				? new NotificationMessageResult.OutcomeUnknown()
				: new NotificationMessageResult.Accepted(response.getMessageUuid().toString());
		} catch (VonageApiResponseException exception) {
			return responseFailure(exception.getStatusCode());
		} catch (VonageClientException exception) {
			return knownUnavailable(exception)
				? new NotificationMessageResult.RequestFailed(NotificationFailureReason.PROVIDER_UNAVAILABLE)
				: new NotificationMessageResult.OutcomeUnknown();
		}
	}

	private static NotificationMessageResult responseFailure(int statusCode) {
		if (statusCode >= 400 && statusCode < 500) {
			return new NotificationMessageResult.RequestFailed(
				NotificationFailureReason.PROVIDER_REQUEST_REJECTED);
		}
		return new NotificationMessageResult.OutcomeUnknown();
	}

	private static boolean knownUnavailable(Throwable exception) {
		for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
			if (cause instanceof ConnectException
				|| cause instanceof NoRouteToHostException
				|| cause instanceof UnknownHostException) {
				return true;
			}
		}
		return false;
	}

	private static String toVonageRecipient(String recipient) {
		return recipient.substring(1);
	}

	private static String toVonageSender(String sender) {
		String number = sender;
		if (sender.startsWith("+")) {
			number = sender.substring(1);
		} else if (sender.startsWith("00")
			&& sender.substring(2).matches("[1-9]\\d{1,14}")) {
			number = sender.substring(2);
		} else {
			return sender;
		}
		if (!number.matches("[1-9]\\d{1,14}")) {
			throw new IllegalArgumentException("numeric sender must be an E.164 number with a leading plus");
		}
		return number;
	}
}
