package com.restaurantreceptionist.notifications;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class NotificationRequestOutcomeServiceTests {

	private static final UUID NOTIFICATION_ID =
		UUID.fromString("00000000-0000-0000-0000-000000000034");

	@Mock
	private ReservationNotificationRepository repository;

	@Mock
	private ReservationNotification notification;

	private NotificationRequestOutcomeService service;

	@BeforeEach
	void setUp() {
		service = new NotificationRequestOutcomeService(repository);
		when(repository.findForUpdateById(NOTIFICATION_ID)).thenReturn(Optional.of(notification));
	}

	@Test
	void recordsAcceptedProviderMessageId() {
		service.record(NOTIFICATION_ID, new NotificationMessageResult.Accepted("fictional-message-id"));

		verify(notification).markAccepted("fictional-message-id");
	}

	@Test
	void recordsKnownRequestFailure() {
		service.record(NOTIFICATION_ID, new NotificationMessageResult.RequestFailed(
			NotificationFailureReason.PROVIDER_REQUEST_REJECTED));

		verify(notification).markRequestFailed(NotificationFailureReason.PROVIDER_REQUEST_REJECTED);
	}

	@Test
	void recordsAmbiguousRequestOutcome() {
		service.record(NOTIFICATION_ID, new NotificationMessageResult.OutcomeUnknown());

		verify(notification).markOutcomeUnknown();
	}
}
