package com.restaurantreceptionist.voice;

/**
 * Spanish prompts spoken after a backend or provider failure (decision 11 of
 * the spec). A technical failure never consumes a caller-input attempt (RN-05)
 * and never implies that a reservation was confirmed (RN-06).
 */
public enum VoiceFailureMessage {

	RETRY_STEP("Lo sentimos, hemos tenido un problema técnico. Le repetimos la última pregunta."),
	RETRY_CONFIRMATION("Lo sentimos, hemos tenido un problema técnico y su reserva todavía no se ha completado. Le repetimos la pregunta."),
	END_CALL("Lo sentimos, ahora mismo no podemos completar su reserva por un problema técnico. No se ha realizado ninguna reserva. Por favor, vuelva a llamar más tarde."),
	END_CALL_OUTCOME_UNKNOWN("Lo sentimos, hemos tenido un problema técnico y en este momento no podemos confirmar el estado de su reserva. Por favor, vuelva a llamar más tarde.");

	public static final String LANGUAGE = "es-ES";

	private final String text;

	VoiceFailureMessage(String text) {
		this.text = text;
	}

	public String text() {
		return text;
	}

	public NccoAction toNcco() {
		return new NccoAction.Talk(text, LANGUAGE);
	}
}
