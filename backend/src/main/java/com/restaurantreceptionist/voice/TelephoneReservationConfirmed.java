package com.restaurantreceptionist.voice;

import java.util.Objects;
import java.util.UUID;

import com.restaurantreceptionist.notifications.SmsEligibility;

/**
 * Published inside the confirmation transaction after #7 persists a telephone reservation.
 *
 * <p>It carries only the reservation ID and the caller's SMS eligibility, never the name or phone number.</p>
 */
public record TelephoneReservationConfirmed(UUID reservationId, SmsEligibility smsEligibility) {

	public TelephoneReservationConfirmed {
		Objects.requireNonNull(reservationId, "reservationId must not be null");
		Objects.requireNonNull(smsEligibility, "smsEligibility must not be null");
	}
}
