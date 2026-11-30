package com.restaurantreceptionist.voice;

public enum VoiceFailureMessage {

	RETRY_STEP("Disculpe, no le he entendido. Por favor, repita su respuesta."),
	RETRY_CONFIRMATION("Disculpe, no le he entendido. Por favor, responda sí o no."),
	END_CALL("Lo sentimos, no podemos completar su reserva en este momento. Gracias por su llamada."),
	END_CALL_OUTCOME_UNKNOWN("No podemos confirmar el resultado de su reserva. Por favor, inténtelo de nuevo más tarde.");

	private final String text;

	VoiceFailureMessage(String text) {
		this.text = text;
	}

	public String text() {
		return text;
	}
}
