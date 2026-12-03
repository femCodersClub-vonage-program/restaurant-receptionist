package com.restaurantreceptionist.voice;

/**
 * Spanish prompts spoken after the caller's own input (silence, unrecognised
 * speech, or an invalid value). These are distinct from {@link VoiceFailureMessage},
 * which covers backend/provider failures, and they consume an RN-05 attempt.
 */
public enum CallerInputRetryMessage {

	RETRY_STEP("Disculpe, no le he entendido. Por favor, repita su respuesta."),
	RETRY_CONFIRMATION("Disculpe, no le he entendido. Por favor, responda sí o no."),
	RETRY_PAST_DATE("Disculpe, hemos entendido una fecha pasada."),
	SAME_ALTERNATIVE_DATE("Ya hemos comprobado esa fecha. Por favor, elija otra."),
	RETRY_TODAY_PAST_HOUR("Hemos entendido que quiere hacer una reserva para hoy a una hora que ya ha transcurrido. Debe indicar una hora futura en el caso de hacer la reserva para hoy."),
	INVALID_PARTY_SIZE("Hemos entendido que quiere hacer una reserva para un número de personas inválido. No se pueden hacer reservas para más de 30 personas."),
	INVALID_ARRIVAL_TIME("La reserva debe hacerse para una hora en la que el restaurante se encuentre abierto, es decir, entre la 1 y las 4 de la tarde o bien entre las 8 y las 11 y media de la noche."),
	INVALID_ALTERNATIVE_TIME("La hora debe corresponder al otro servicio que acaba de aceptar."),
	END_CALL("Lo sentimos, no podemos completar su reserva en este momento. Gracias por su llamada.");

	private final String text;

	CallerInputRetryMessage(String text) {
		this.text = text;
	}

	public String text() {
		return text;
	}
}
