package com.restaurantreceptionist.voice;

import java.util.Optional;

import com.restaurantreceptionist.reservations.ReservationField;

public enum CurrentStep {
	INITIAL_GREETING,
	RESERVATION_DATE,
	ARRIVAL_TIME,
	PARTY_SIZE,
	FIRST_NAME,
	LAST_NAME,
	PHONE_NUMBER,
	SMS_CAPABILITY,
	FINAL_CONFIRMATION;

	/**
	 * The capture step a purpose starts at, when it has a fixed one. A
	 * correction has no fixed step — it targets whichever field the caller
	 * wants to change — so it is empty and resolved through
	 * {@link #fromReservationField} instead.
	 */
	public static Optional<CurrentStep> fromCapturePurpose(CapturePurpose purpose) {
		if (purpose == null) throw new IllegalArgumentException("Can not get CurrentStep because purpose is null");
		return switch (purpose) {
			case INITIAL, ALTERNATIVE_DATE -> Optional.of(RESERVATION_DATE);
			case ALTERNATIVE_TIME -> Optional.of(ARRIVAL_TIME);
			case CORRECTION -> Optional.empty();
		};
	}

	/**
	 * Maps a correctable reservation field to the capture step that re-captures
	 * it. SMS capability is deliberately absent: correcting the phone number
	 * re-asks SMS eligibility, so it is never corrected on its own (RN-08).
	 */
	public static CurrentStep fromReservationField(ReservationField field) {
		return switch (field) {
			case RESERVATION_DATE -> RESERVATION_DATE;
			case ARRIVAL_TIME -> ARRIVAL_TIME;
			case PARTY_SIZE -> PARTY_SIZE;
			case FIRST_NAME -> FIRST_NAME;
			case LAST_NAME -> LAST_NAME;
			case PHONE_NUMBER -> PHONE_NUMBER;
		};
	}
}
