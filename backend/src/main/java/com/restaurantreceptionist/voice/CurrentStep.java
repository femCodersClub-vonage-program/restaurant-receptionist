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
	FINAL_CONFIRMATION,
	OFFERING_SAME_DATE_SERVICE,
	CORRECTION_FIELD;

	public static Optional<CurrentStep> fromCapturePurpose(CapturePurpose purpose) {
		if (purpose == null) throw new IllegalArgumentException("Can not get CurrentStep because purpose is null");
		return switch (purpose) {
			case INITIAL, ALTERNATIVE_DATE -> Optional.of(RESERVATION_DATE);
			case ALTERNATIVE_TIME -> Optional.of(ARRIVAL_TIME);
			case CORRECTION -> Optional.empty();
		};
	}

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

	public String getPrompt() {
		return switch (this) {
			case RESERVATION_DATE -> "¿Para qué día le gustaría reservar? Por favor, indique una fecha futura concreta.";
			case ARRIVAL_TIME -> "¿A qué hora le gustaría que fuera la reserva? Por favor, indique una hora concreta.";
			case PARTY_SIZE -> "¿Para cuántas personas será la reserva? Por favor, indique un número concreto que no supere las 30 personas";
			case FIRST_NAME -> "¿Cuál es su nombre?";
			case LAST_NAME -> "¿Cuáles son sus apellidos?";
			case PHONE_NUMBER -> "Por favor, dígame un número de teléfono de contacto de España.";
			case SMS_CAPABILITY -> "¿Puede recibir mensajes de texto, SMS, en este número? Por favor, responda sí o no.";
			case INITIAL_GREETING, FINAL_CONFIRMATION, OFFERING_SAME_DATE_SERVICE, CORRECTION_FIELD ->
				throw new IllegalStateException("No capture prompt for step " + this.name());
		};
	}
}
