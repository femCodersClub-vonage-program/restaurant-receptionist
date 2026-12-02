package com.restaurantreceptionist.voice;

import com.restaurantreceptionist.reservations.DiningSession;

import java.util.Objects;

/**
 * Spanish question offering the other service on the same date when the requested one is full (RN-02).
 *
 * <p>Built only from validated data and asked only when the other service has capacity for the party.
 * It never states that a reservation is made (RN-06).</p>
 */
public final class SameDateOfferQuestion {

	private SameDateOfferQuestion() {
	}

	public static String text(DiningSession fullService, int partySize) {
		Objects.requireNonNull(fullService, "fullService must not be null");
		String offeredService = serviceName(fullService.opposite());
		return "Lo sentimos, para " + serviceName(fullService) + " de ese día no tenemos sitio "
			+ ConfirmationReadback.partySize(partySize)
			+ ", pero sí para " + offeredService
			+ ". ¿Quiere reservar para " + offeredService + "?";
	}

	private static String serviceName(DiningSession service) {
		return switch (service) {
			case LUNCH -> "la comida";
			case DINNER -> "la cena";
		};
	}
}
