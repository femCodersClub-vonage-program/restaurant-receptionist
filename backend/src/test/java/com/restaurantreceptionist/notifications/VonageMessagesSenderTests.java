package com.restaurantreceptionist.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.net.ConnectException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.vonage.client.VonageClientException;
import com.vonage.client.messages.MessageResponseException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.vonage.client.messages.Channel;
import com.vonage.client.messages.MessageRequest;
import com.vonage.client.messages.MessageResponse;
import com.vonage.client.messages.MessagesClient;
import com.vonage.client.messages.sms.SmsTextRequest;
import com.vonage.client.common.MessageType;

@ExtendWith(MockitoExtension.class)
class VonageMessagesSenderTests {

	private static final UUID NOTIFICATION_ID =
		UUID.fromString("00000000-0000-0000-0000-000000000033");
	private static final UUID MESSAGE_ID =
		UUID.fromString("00000000-0000-0000-0000-000000000099");
	private static final String RECIPIENT = "+34600000000";
	private static final String SENDER = "Restaurant";
	private static final String TEXT = "Fictional reservation confirmation";

	@Mock
	private MessagesClient messagesClient;

	@Mock
	private MessageResponse response;

	private VonageMessagesSender sender;

	@BeforeEach
	void setUp() {
		sender = new VonageMessagesSender(messagesClient, SENDER);
	}

	@Test
	void sendsSmsWithTheNotificationUuidAsClientReference() {
		when(messagesClient.sendMessage(any(MessageRequest.class))).thenReturn(response);
		when(response.getMessageUuid()).thenReturn(MESSAGE_ID);

		var result = sender.send(new NotificationMessageRequest(NOTIFICATION_ID, RECIPIENT, TEXT));

		assertThat(result).isEqualTo(new NotificationMessageResult.Accepted(MESSAGE_ID.toString()));
		ArgumentCaptor<MessageRequest> requestCaptor = ArgumentCaptor.forClass(MessageRequest.class);
		verify(messagesClient).sendMessage(requestCaptor.capture());
		assertThat(requestCaptor.getValue()).isInstanceOf(SmsTextRequest.class);

		var request = (SmsTextRequest) requestCaptor.getValue();
		assertThat(request.getChannel()).isEqualTo(Channel.SMS);
		assertThat(request.getMessageType()).isEqualTo(MessageType.TEXT);
		assertThat(request.getFrom()).isEqualTo(SENDER);
		assertThat(request.getTo()).isEqualTo("34600000000");
		assertThat(request.getText()).isEqualTo(TEXT);
		assertThat(request.getClientRef()).isEqualTo(NOTIFICATION_ID.toString());
	}

	@Test
	void treatsSuccessfulResponseWithoutUsableMessageUuidAsUnknown() {
		when(messagesClient.sendMessage(any(MessageRequest.class))).thenReturn(response);

		var result = sender.send(new NotificationMessageRequest(NOTIFICATION_ID, RECIPIENT, TEXT));

		assertThat(result).isEqualTo(new NotificationMessageResult.OutcomeUnknown());
	}

	@Test
	void treatsRateLimitResponseAsKnownRejectionWithoutRetry() {
		var exception = org.mockito.Mockito.mock(MessageResponseException.class);
		when(exception.getStatusCode()).thenReturn(429);
		when(messagesClient.sendMessage(any(MessageRequest.class))).thenThrow(exception);

		var result = sender.send(new NotificationMessageRequest(NOTIFICATION_ID, RECIPIENT, TEXT));

		assertThat(result).isEqualTo(new NotificationMessageResult.RequestFailed(
			NotificationFailureReason.PROVIDER_REQUEST_REJECTED));
		verify(messagesClient).sendMessage(any(MessageRequest.class));
	}

	@Test
	void treatsProviderRejectionAsKnownFailureWithoutExposingProviderDetails() {
		var exception = org.mockito.Mockito.mock(MessageResponseException.class);
		when(exception.getStatusCode()).thenReturn(422);
		when(messagesClient.sendMessage(any(MessageRequest.class))).thenThrow(exception);

		var result = sender.send(new NotificationMessageRequest(NOTIFICATION_ID, RECIPIENT, TEXT));

		assertThat(result).isEqualTo(new NotificationMessageResult.RequestFailed(
			NotificationFailureReason.PROVIDER_REQUEST_REJECTED));
	}

	@Test
	void treatsServerErrorAsAmbiguous() {
		var exception = org.mockito.Mockito.mock(MessageResponseException.class);
		when(exception.getStatusCode()).thenReturn(503);
		when(messagesClient.sendMessage(any(MessageRequest.class))).thenThrow(exception);

		var result = sender.send(new NotificationMessageRequest(NOTIFICATION_ID, RECIPIENT, TEXT));

		assertThat(result).isEqualTo(new NotificationMessageResult.OutcomeUnknown());
	}

	@Test
	void treatsConnectionFailureAsKnownUnavailable() {
		when(messagesClient.sendMessage(any(MessageRequest.class)))
			.thenThrow(new VonageClientException(new ConnectException("connection refused")));

		var result = sender.send(new NotificationMessageRequest(NOTIFICATION_ID, RECIPIENT, TEXT));

		assertThat(result).isEqualTo(new NotificationMessageResult.RequestFailed(
			NotificationFailureReason.PROVIDER_UNAVAILABLE));
	}

	@Test
	void treatsReadTimeoutAsAmbiguous() {
		when(messagesClient.sendMessage(any(MessageRequest.class)))
			.thenThrow(new VonageClientException(new SocketTimeoutException("read timed out")));

		var result = sender.send(new NotificationMessageRequest(NOTIFICATION_ID, RECIPIENT, TEXT));

		assertThat(result).isEqualTo(new NotificationMessageResult.OutcomeUnknown());
	}

	@Test
	void treatsConnectionResetAsAmbiguousBecauseTransmissionMayHaveStarted() {
		when(messagesClient.sendMessage(any(MessageRequest.class)))
			.thenThrow(new VonageClientException(new SocketException("connection reset")));

		var result = sender.send(new NotificationMessageRequest(NOTIFICATION_ID, RECIPIENT, TEXT));

		assertThat(result).isEqualTo(new NotificationMessageResult.OutcomeUnknown());
	}

	@Test
	void serializesConcurrentCallsToTheSharedMessagesClient() throws Exception {
		UUID secondNotificationId = UUID.fromString("00000000-0000-0000-0000-000000000044");
		var secondRequest = new NotificationMessageRequest(secondNotificationId, RECIPIENT, TEXT);
		var firstCallEntered = new CountDownLatch(1);
		var releaseFirstCall = new CountDownLatch(1);
		var secondCallEntered = new CountDownLatch(1);
		var secondTaskStarted = new CountDownLatch(1);
		var activeCalls = new AtomicInteger();
		var maximumConcurrentCalls = new AtomicInteger();
		var callCount = new AtomicInteger();
		when(messagesClient.sendMessage(any(MessageRequest.class))).thenAnswer(invocation -> {
			int active = activeCalls.incrementAndGet();
			maximumConcurrentCalls.accumulateAndGet(active, Math::max);
			try {
				if (callCount.incrementAndGet() == 1) {
					firstCallEntered.countDown();
					if (!releaseFirstCall.await(5, TimeUnit.SECONDS)) {
						throw new IllegalStateException("Timed out waiting to release the first SDK call");
					}
				} else {
					secondCallEntered.countDown();
				}
				return response;
			} finally {
				activeCalls.decrementAndGet();
			}
		});
		when(response.getMessageUuid()).thenReturn(MESSAGE_ID);
		ExecutorService executor = Executors.newFixedThreadPool(2);

		try {
			Future<NotificationMessageResult> firstResult = executor.submit(
				() -> sender.send(new NotificationMessageRequest(NOTIFICATION_ID, RECIPIENT, TEXT)));
			assertThat(firstCallEntered.await(5, TimeUnit.SECONDS)).isTrue();

			Future<NotificationMessageResult> secondResult = executor.submit(() -> {
				secondTaskStarted.countDown();
				return sender.send(secondRequest);
			});
			assertThat(secondTaskStarted.await(5, TimeUnit.SECONDS)).isTrue();
			assertThat(secondCallEntered.await(100, TimeUnit.MILLISECONDS)).isFalse();

			releaseFirstCall.countDown();
			assertThat(secondCallEntered.await(5, TimeUnit.SECONDS)).isTrue();
			assertThat(firstResult.get(5, TimeUnit.SECONDS))
				.isEqualTo(new NotificationMessageResult.Accepted(MESSAGE_ID.toString()));
			assertThat(secondResult.get(5, TimeUnit.SECONDS))
				.isEqualTo(new NotificationMessageResult.Accepted(MESSAGE_ID.toString()));
			assertThat(maximumConcurrentCalls).hasValue(1);
		} finally {
			releaseFirstCall.countDown();
			executor.shutdownNow();
		}
	}

	@Test
	void rejectsRecipientThatIsNotE164BeforeCallingProvider() {
		assertThatThrownBy(() ->
			sender.send(new NotificationMessageRequest(NOTIFICATION_ID, "0034600000000", TEXT)))
			.isInstanceOf(IllegalArgumentException.class);
		verifyNoInteractions(messagesClient);
	}

	@Test
	void removesLeadingPlusFromConfiguredInternationalSenderNumber() {
		var response = org.mockito.Mockito.mock(MessageResponse.class);
		when(messagesClient.sendMessage(any(MessageRequest.class))).thenReturn(response);
		when(response.getMessageUuid()).thenReturn(MESSAGE_ID);
		var internationalNumberSender = new VonageMessagesSender(messagesClient, "+34910000000");

		internationalNumberSender.send(new NotificationMessageRequest(NOTIFICATION_ID, RECIPIENT, TEXT));

		ArgumentCaptor<MessageRequest> requestCaptor = ArgumentCaptor.forClass(MessageRequest.class);
		verify(messagesClient).sendMessage(requestCaptor.capture());
		assertThat(((SmsTextRequest) requestCaptor.getValue()).getFrom()).isEqualTo("34910000000");
	}

	@Test
	void removesLeadingDoubleZeroFromConfiguredInternationalSenderNumber() {
		when(messagesClient.sendMessage(any(MessageRequest.class))).thenReturn(response);
		when(response.getMessageUuid()).thenReturn(MESSAGE_ID);
		var internationalNumberSender = new VonageMessagesSender(messagesClient, "0034910000000");

		internationalNumberSender.send(new NotificationMessageRequest(NOTIFICATION_ID, RECIPIENT, TEXT));

		ArgumentCaptor<MessageRequest> requestCaptor = ArgumentCaptor.forClass(MessageRequest.class);
		verify(messagesClient).sendMessage(requestCaptor.capture());
		assertThat(((SmsTextRequest) requestCaptor.getValue()).getFrom()).isEqualTo("34910000000");
	}

	@Test
	void rejectsMalformedNumericSenderWhenConstructed() {
		assertThatThrownBy(() -> new VonageMessagesSender(messagesClient, "+34invalid"))
			.isInstanceOf(IllegalArgumentException.class);
		verifyNoInteractions(messagesClient);
	}
}
