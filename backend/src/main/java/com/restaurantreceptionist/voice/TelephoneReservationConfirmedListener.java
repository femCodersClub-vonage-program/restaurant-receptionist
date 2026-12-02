package com.restaurantreceptionist.voice;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.restaurantreceptionist.notifications.ReservationNotificationRequestService;

/**
 * Requests the confirmation SMS once the telephone reservation is committed (RN-06).
 *
 * <p>A notification failure never affects the persisted reservation or the call response, so it is logged and not propagated.</p>
 */
@Component
public class TelephoneReservationConfirmedListener {

	private static final Logger log = LoggerFactory.getLogger(TelephoneReservationConfirmedListener.class);

	private final ReservationNotificationRequestService notificationRequestService;

	public TelephoneReservationConfirmedListener(ReservationNotificationRequestService notificationRequestService) {
		this.notificationRequestService = notificationRequestService;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onConfirmed(TelephoneReservationConfirmed event) {
		try {
			notificationRequestService.request(event.reservationId(), event.smsEligibility());
		} catch (RuntimeException exception) {
			log.error("Notification request failed after telephone reservation {} was committed ({})", event.reservationId(), exception.getClass().getSimpleName());
		}
	}
}
