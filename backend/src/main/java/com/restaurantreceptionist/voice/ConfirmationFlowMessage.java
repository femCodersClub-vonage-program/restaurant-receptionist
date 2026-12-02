package com.restaurantreceptionist.voice;

/**
 * Spanish messages spoken by the final-confirmation and same-date alternative flow (#37).
 *
 * <p>Only {@link #CONFIRMED} states that a reservation exists, and it is spoken only after the confirmation transaction commits (RN-06). No message promises an SMS (RN-08). The messages that end the call without a reservation are used only when nothing was persisted.</p>
 */
public enum ConfirmationFlowMessage {

	CONFIRMED("Su reserva ha quedado confirmada. Gracias por su llamada."),
	REFUSED("De acuerdo, no se ha realizado ninguna reserva. Gracias por su llamada."),
	NO_ALTERNATIVE_LEFT("Lo sentimos, no tenemos disponibilidad en las fechas indicadas. No se ha realizado ninguna reserva. Gracias por su llamada."),
	CORRECTIONS_EXHAUSTED("Lo sentimos, no podemos hacer más cambios en esta llamada. No se ha realizado ninguna reserva. Puede volver a llamar para empezar de nuevo."),
	ASK_CORRECTION_FIELD("¿Qué dato quiere cambiar: la fecha, la hora, el número de personas, el nombre, los apellidos o el teléfono?"),
	ANOTHER_DATE("Podemos buscar otra fecha.");

	private final String text;

	ConfirmationFlowMessage(String text) {
		this.text = text;
	}

	public String text() {
		return text;
	}
}
