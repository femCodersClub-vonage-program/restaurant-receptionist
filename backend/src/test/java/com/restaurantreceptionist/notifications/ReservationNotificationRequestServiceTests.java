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
			NOTIFICATION_ID,
			"+34600000000",
			"Tu reserva está confirmada para el 14/05/2027 a las 13:30 para 2 personas. ¡Te esperamos!");
		var result = new NotificationMessageResult.Accepted("fictional-message-id");
		when(preparationService.prepare(RESERVATION_ID, SmsEligibility.CAN_RECEIVE_SMS))
			.thenReturn(Optional.of(request));
		when(messageSender.send(request)).thenReturn(result);

		service.request(RESERVATION_ID, SmsEligibility.CAN_RECEIVE_SMS);

		InOrder inOrder = inOrder(preparationService, messageSender, outcomeService);
		inOrder.verify(preparationService)
			.prepare(RESERVATION_ID, SmsEligibility.CAN_RECEIVE_SMS);
		inOrder.verify(messageSender).send(request);
		inOrder.verify(outcomeService).record(NOTIFICATION_ID, result);
	}

	@Test
	void doesNotSendWhenPreparationHasNoRequestToMake() {
		when(preparationService.prepare(RESERVATION_ID, SmsEligibility.UNKNOWN))
			.thenReturn(Optional.empty());

		service.request(RESERVATION_ID, SmsEligibility.UNKNOWN);

		verifyNoInteractions(messageSender, outcomeService);
	}

	@Test
	void doesNotPrepareANotificationWhenMessagesAreDisabled() {
		service = new ReservationNotificationRequestService(
			preparationService, Optional.empty(), outcomeService);

		service.request(RESERVATION_ID, SmsEligibility.CAN_RECEIVE_SMS);

		verifyNoInteractions(preparationService, messageSender, outcomeService);
	}

	@Test
	void recordsCannotReceiveReasonWhenMessagesAreDisabled() {
		service = new ReservationNotificationRequestService(
			preparationService, Optional.empty(), outcomeService);
		when(preparationService.prepare(RESERVATION_ID, SmsEligibility.CANNOT_RECEIVE_SMS))
			.thenReturn(Optional.empty());

		service.request(RESERVATION_ID, SmsEligibility.CANNOT_RECEIVE_SMS);

		org.mockito.Mockito.verify(preparationService)
			.prepare(RESERVATION_ID, SmsEligibility.CANNOT_RECEIVE_SMS);
		verifyNoInteractions(messageSender, outcomeService);
	}

	@Test
	void recordsUnknownReasonWhenMessagesAreDisabled() {
		service = new ReservationNotificationRequestService(
			preparationService, Optional.empty(), outcomeService);
		when(preparationService.prepare(RESERVATION_ID, SmsEligibility.UNKNOWN))
			.thenReturn(Optional.empty());

		service.request(RESERVATION_ID, SmsEligibility.UNKNOWN);

		org.mockito.Mockito.verify(preparationService)
			.prepare(RESERVATION_ID, SmsEligibility.UNKNOWN);
		verifyNoInteractions(messageSender, outcomeService);
	}

	@Test
	void recordsOutcomeAsUnknownWhenUnexpectedSenderFailureIsThrown() {
		var request = new NotificationMessageRequest(
			NOTIFICATION_ID,
			"+34600000000",
			"Tu reserva está confirmada para el 14/05/2027 a las 13:30 para 2 personas. ¡Te esperamos!");
		when(preparationService.prepare(RESERVATION_ID, SmsEligibility.CAN_RECEIVE_SMS))
			.thenReturn(Optional.of(request));
		when(messageSender.send(request)).thenThrow(new IllegalStateException("sender failure"));

		service.request(RESERVATION_ID, SmsEligibility.CAN_RECEIVE_SMS);

		org.mockito.Mockito.verify(outcomeService).record(
			NOTIFICATION_ID, new NotificationMessageResult.OutcomeUnknown());
	}
}
