package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.restaurantreceptionist.notifications.ReservationNotificationRequestService;
import com.restaurantreceptionist.notifications.SmsEligibility;

@ExtendWith(MockitoExtension.class)
class TelephoneReservationConfirmedListenerTests {

	@Mock
	private ReservationNotificationRequestService notificationRequestService;

	@InjectMocks
	private TelephoneReservationConfirmedListener listener;

	@Test
	void requestsNotificationForTheConfirmedReservation() {
		var reservationId = UUID.randomUUID();

		listener.onConfirmed(new TelephoneReservationConfirmed(reservationId, SmsEligibility.CAN_RECEIVE_SMS));

		verify(notificationRequestService).request(reservationId, SmsEligibility.CAN_RECEIVE_SMS);
	}

	@Test
	void doesNotPropagateNotificationFailure() {
		doThrow(new IllegalStateException("database unavailable"))
			.when(notificationRequestService).request(any(), any());
		var event = new TelephoneReservationConfirmed(UUID.randomUUID(), SmsEligibility.UNKNOWN);

		assertThatCode(() -> listener.onConfirmed(event)).doesNotThrowAnyException();
	}

	@Test
	void eventRejectsMissingReservationId() {
		assertThatNullPointerException().isThrownBy(() -> new TelephoneReservationConfirmed(null, SmsEligibility.UNKNOWN));
	}
}
