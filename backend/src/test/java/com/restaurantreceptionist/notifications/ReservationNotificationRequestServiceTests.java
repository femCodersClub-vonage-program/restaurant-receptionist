package com.restaurantreceptionist.notifications;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReservationNotificationRequestServiceTests {

	private static final UUID RESERVATION_ID =
		UUID.fromString("00000000-0000-0000-0000-000000000033");
	private static final UUID NOTIFICATION_ID =
		UUID.fromString("00000000-0000-0000-0000-000000000034");

	@Mock
	private NotificationRequestPreparationService preparationService;

	@Mock
	private NotificationMessageSender messageSender;

	@Mock
	private NotificationRequestOutcomeService outcomeService;

	private ReservationNotificationRequestService service;

	@BeforeEach
	void setUp() {
		service = new ReservationNotificationRequestService(
			preparationService, Optional.of(messageSender), outcomeService);
	}

	@Test
	void sendsOnlyAfterPreparationAndRecordsTheReturnedOutcome() {
		var request = new NotificationMessageRequest(
			NOTIFICATION_ID, "+34600000000", "Fictional confirmation");
		var result = new NotificationMessageResult.Accepted("fictional-message-id");
		when(preparationService.prepare(RESERVATION_ID, SmsEligibility.CAN_RECEIVE_SMS, "Fictional confirmation"))
			.thenReturn(Optional.of(request));
		when(messageSender.send(request)).thenReturn(result);

		service.request(RESERVATION_ID, SmsEligibility.CAN_RECEIVE_SMS, "Fictional confirmation");

		InOrder inOrder = inOrder(preparationService, messageSender, outcomeService);
		inOrder.verify(preparationService)
			.prepare(RESERVATION_ID, SmsEligibility.CAN_RECEIVE_SMS, "Fictional confirmation");
		inOrder.verify(messageSender).send(request);
		inOrder.verify(outcomeService).record(NOTIFICATION_ID, result);
	}

	@Test
	void doesNotSendWhenPreparationHasNoRequestToMake() {
		when(preparationService.prepare(RESERVATION_ID, SmsEligibility.UNKNOWN, null))
			.thenReturn(Optional.empty());

		service.request(RESERVATION_ID, SmsEligibility.UNKNOWN, null);

		verifyNoInteractions(messageSender, outcomeService);
	}

	@Test
	void doesNotPrepareANotificationWhenMessagesAreDisabled() {
		service = new ReservationNotificationRequestService(
			preparationService, Optional.empty(), outcomeService);

		service.request(RESERVATION_ID, SmsEligibility.CAN_RECEIVE_SMS, "Fictional confirmation");

		verifyNoInteractions(preparationService, messageSender, outcomeService);
	}

	@Test
	void recordsCannotReceiveReasonWhenMessagesAreDisabled() {
		service = new ReservationNotificationRequestService(
			preparationService, Optional.empty(), outcomeService);
		when(preparationService.prepare(
			RESERVATION_ID, SmsEligibility.CANNOT_RECEIVE_SMS, null)).thenReturn(Optional.empty());

		service.request(RESERVATION_ID, SmsEligibility.CANNOT_RECEIVE_SMS, null);

		org.mockito.Mockito.verify(preparationService)
			.prepare(RESERVATION_ID, SmsEligibility.CANNOT_RECEIVE_SMS, null);
		verifyNoInteractions(messageSender, outcomeService);
	}

	@Test
	void recordsUnknownReasonWhenMessagesAreDisabled() {
		service = new ReservationNotificationRequestService(
			preparationService, Optional.empty(), outcomeService);
		when(preparationService.prepare(RESERVATION_ID, SmsEligibility.UNKNOWN, null))
			.thenReturn(Optional.empty());

		service.request(RESERVATION_ID, SmsEligibility.UNKNOWN, null);

		org.mockito.Mockito.verify(preparationService)
			.prepare(RESERVATION_ID, SmsEligibility.UNKNOWN, null);
		verifyNoInteractions(messageSender, outcomeService);
	}

	@Test
	void recordsOutcomeAsUnknownWhenUnexpectedSenderFailureIsThrown() {
		var request = new NotificationMessageRequest(NOTIFICATION_ID, "+34600000000", "Fictional confirmation");
		when(preparationService.prepare(RESERVATION_ID, SmsEligibility.CAN_RECEIVE_SMS, "Fictional confirmation"))
			.thenReturn(Optional.of(request));
		when(messageSender.send(request)).thenThrow(new IllegalStateException("sender failure"));

		service.request(RESERVATION_ID, SmsEligibility.CAN_RECEIVE_SMS, "Fictional confirmation");

		org.mockito.Mockito.verify(outcomeService).record(
			NOTIFICATION_ID, new NotificationMessageResult.OutcomeUnknown());
	}
}
