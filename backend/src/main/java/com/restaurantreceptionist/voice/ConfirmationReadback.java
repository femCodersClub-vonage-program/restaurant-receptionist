package com.restaurantreceptionist.voice;

import com.restaurantreceptionist.reservations.ConfirmedReservationCommand;

import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;

/**
 * Spanish summary read back before final confirmation (RN-04).
 *
 * <p>It includes the complete interpreted date (RN-03) and the contact number (RN-08), and it never states that the reservation is already made (RN-06). The text contains personal data and must never be logged.</p>
 */
public final class ConfirmationReadback {

	private static final Locale SPANISH = Locale.forLanguageTag(VoiceFailureMessage.LANGUAGE);

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM 'de' yyyy", SPANISH);

	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

	private ConfirmationReadback() {
	}

	public static String text(ConfirmedReservationCommand command) {
		Objects.requireNonNull(command, "command must not be null");
		return "Le resumo su reserva: a nombre de " + command.firstName() + " " + command.lastName()
			+ ", para el " + command.reservationDate().format(DATE)
			+ ", a las " + command.arrivalTime().format(TIME)
			+ ", " + partySize(command.partySize())
			+ ". Teléfono de contacto: " + digits(command.phoneNumber())
			+ ". ¿Son correctos los datos?";
	}

	private static String partySize(int partySize) {
		return partySize == 1 ? "para 1 persona" : "para " + partySize + " personas";
	}

	private static String digits(String phoneNumber) {
		String digitsOnly = phoneNumber.replaceAll("\\D", "");
		String national = digitsOnly.substring(digitsOnly.length() - 9);
		return String.join(" ", national.split(""));
	}
}
