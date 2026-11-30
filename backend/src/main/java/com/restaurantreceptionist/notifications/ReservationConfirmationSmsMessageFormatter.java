package com.restaurantreceptionist.notifications;

import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;

import com.restaurantreceptionist.reservations.Reservation;

final class ReservationConfirmationSmsMessageFormatter {

	private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT);
	private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);

	private ReservationConfirmationSmsMessageFormatter() {
	}

	static String format(Reservation reservation) {
		Objects.requireNonNull(reservation, "reservation must not be null");
		String partySize = reservation.getPartySize() == 1
			? "1 persona"
			: reservation.getPartySize() + " personas";

		return "Tu reserva está confirmada para el %s a las %s para %s. ¡Te esperamos!".formatted(
			reservation.getReservationDate().format(DATE_FORMAT),
			reservation.getArrivalTime().format(TIME_FORMAT),
			partySize);
	}
}
