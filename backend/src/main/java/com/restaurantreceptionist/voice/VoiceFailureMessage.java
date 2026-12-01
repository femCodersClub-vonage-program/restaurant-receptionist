package com.restaurantreceptionist.voice;

public enum VoiceFailureMessage {

	RETRY_STEP("Disculpe, no le he entendido. Por favor, repita su respuesta."),
	RETRY_CONFIRMATION("Disculpe, no le he entendido. Por favor, responda sí o no."),
	END_CALL("Lo sentimos, no podemos completar su reserva en este momento. Gracias por su llamada."),
	END_CALL_OUTCOME_UNKNOWN("No podemos confirmar el resultado de su reserva. Por favor, inténtelo de nuevo más tarde."),
	RETRY_PAST_DATE("Disculpe, hemos entendido una fecha pasada."),
	RETRY_TODAY_PAST_HOUR("Hemos entendido que quiere hacer una reserva para hoy a una hora que ya ha transcurrido. Debe indicar una hora futura en el caso de hacer la reserva para hoy."),
	INVALID_PARTY_SIZE("Hemos entendido que quiere hacer una reserva para un número de personas inválido. No se pueden hacer reservas para más de 30 personas."),
	INVALID_ARRIVAL_TIME("La reserva debe hacerse para una hora en la que el restaurante se encuentre abierto, es decir, entre la 1 y las 4 de la tarde o bien entre las 8 y las 11 y media de la noche.");

	private final String text;

	VoiceFailureMessage(String text) {
		this.text = text;
	}

	public String text() {
		return text;
	}
}
