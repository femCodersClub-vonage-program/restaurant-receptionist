package com.restaurantreceptionist.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.restaurantreceptionist.reservations.DiningSession;
import com.restaurantreceptionist.reservations.Reservation;
import com.restaurantreceptionist.reservations.ReservationRepository;

@ExtendWith(MockitoExtension.class)
class NotificationRequestPreparationServiceTests {

	private static final UUID RESERVATION_ID =
		UUID.fromString("00000000-0000-0000-0000-000000000033");
	private static final UUID NOTIFICATION_ID =
		UUID.fromString("00000000-0000-0000-0000-000000000034");
	private static final String TEXT = "Fictional reservation confirmation";

	@Mock
	private ReservationRepository reservationRepository;

	@Mock
	private ReservationNotificationRepository notificationRepository;

	@Mock
	private ReservationNotification savedNotification;

	private NotificationRequestPreparationService service;

	@BeforeEach
	void setUp() {
		service = new NotificationRequestPreparationService(reservationRepository, notificationRepository);
	}

	@Test
	void preparesPendingNotificationAndMessageForEligibleReservation() {
		stubReservationAndNoExistingNotification();
		stubSavedNotification();

		var prepared = service.prepare(RESERVATION_ID, SmsEligibility.CAN_RECEIVE_SMS, TEXT);

		assertThat(prepared).contains(new NotificationMessageRequest(NOTIFICATION_ID, "+34600000000", TEXT));
		ArgumentCaptor<ReservationNotification> notificationCaptor =
			ArgumentCaptor.forClass(ReservationNotification.class);
		verify(notificationRepository).saveAndFlush(notificationCaptor.capture());
		assertThat(notificationCaptor.getValue().getStatus()).isEqualTo(NotificationStatus.PENDING);
	}

	@Test
	void persistsNoRequestReasonWhenContactCannotReceiveSms() {
		stubReservationAndNoExistingNotification();

		var prepared = service.prepare(RESERVATION_ID, SmsEligibility.CANNOT_RECEIVE_SMS, null);

		assertThat(prepared).isEmpty();
		ArgumentCaptor<ReservationNotification> notificationCaptor =
			ArgumentCaptor.forClass(ReservationNotification.class);
		verify(notificationRepository).saveAndFlush(notificationCaptor.capture());
		assertThat(notificationCaptor.getValue().getStatus())
			.isEqualTo(NotificationStatus.NOT_REQUESTED_CANNOT_RECEIVE);
	}

	@Test
	void persistsDistinctNoRequestReasonWhenSmsCapabilityIsUnknown() {
		stubReservationAndNoExistingNotification();

		var prepared = service.prepare(RESERVATION_ID, SmsEligibility.UNKNOWN, null);

		assertThat(prepared).isEmpty();
		ArgumentCaptor<ReservationNotification> notificationCaptor =
			ArgumentCaptor.forClass(ReservationNotification.class);
		verify(notificationRepository).saveAndFlush(notificationCaptor.capture());
		assertThat(notificationCaptor.getValue().getStatus())
			.isEqualTo(NotificationStatus.NOT_REQUESTED_CAPABILITY_UNKNOWN);
	}

	@Test
	void doesNotCreateOrSendAnotherNotificationForAnExistingReservationNotification() {
		when(reservationRepository.findForUpdateById(RESERVATION_ID)).thenReturn(Optional.of(reservation()));
		when(notificationRepository.findByReservationId(RESERVATION_ID))
			.thenReturn(Optional.of(savedNotification));

		var prepared = service.prepare(RESERVATION_ID, SmsEligibility.CAN_RECEIVE_SMS, TEXT);

		assertThat(prepared).isEmpty();
		verify(notificationRepository, never()).saveAndFlush(any());
	}

	@Test
	void refusesToPrepareNotificationForMissingReservation() {
		when(reservationRepository.findForUpdateById(RESERVATION_ID)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.prepare(RESERVATION_ID, SmsEligibility.CAN_RECEIVE_SMS, TEXT))
			.isInstanceOf(IllegalArgumentException.class);
		verifyNoInteractions(notificationRepository);
	}

	@Test
	void validatesTextBeforePersistingPendingNotification() {
		stubReservationAndNoExistingNotification();

		assertThatThrownBy(() ->
			service.prepare(RESERVATION_ID, SmsEligibility.CAN_RECEIVE_SMS, "x".repeat(1001)))
			.isInstanceOf(IllegalArgumentException.class);

		verify(notificationRepository, never()).saveAndFlush(any());
	}

	@Test
	void validatesRecipientBeforePersistingPendingNotification() {
		when(reservationRepository.findForUpdateById(RESERVATION_ID))
			.thenReturn(Optional.of(reservationWithPhone("0034600000000")));
		when(notificationRepository.findByReservationId(RESERVATION_ID)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.prepare(RESERVATION_ID, SmsEligibility.CAN_RECEIVE_SMS, TEXT))
			.isInstanceOf(IllegalArgumentException.class);

		verify(notificationRepository, never()).saveAndFlush(any());
	}

	private void stubReservationAndNoExistingNotification() {
		when(reservationRepository.findForUpdateById(RESERVATION_ID)).thenReturn(Optional.of(reservation()));
		when(notificationRepository.findByReservationId(RESERVATION_ID)).thenReturn(Optional.empty());
	}

	private void stubSavedNotification() {
		when(notificationRepository.saveAndFlush(any(ReservationNotification.class)))
			.thenReturn(savedNotification);
		when(savedNotification.getId()).thenReturn(NOTIFICATION_ID);
	}

	private static Reservation reservation() {
		return reservationWithPhone("+34600000000");
	}

	private static Reservation reservationWithPhone(String phoneNumber) {
		return new Reservation(
			"Fictional",
			"Guest",
			phoneNumber,
			LocalDate.of(2027, 5, 14),
			LocalTime.of(13, 30),
			DiningSession.LUNCH,
			(short) 2);
	}
}
