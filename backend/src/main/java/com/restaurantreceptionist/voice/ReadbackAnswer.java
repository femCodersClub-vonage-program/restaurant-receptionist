package com.restaurantreceptionist.voice;

import java.util.Set;

/**
 * The caller's answer to the readback question "¿Son correctos los datos?" (RN-04).
 *
 * <p>The whole normalised utterance must match an approved phrase. A partial, mixed, or unknown answer is {@link #NOT_UNDERSTOOD}: it consumes a confirmation attempt and never persists a reservation (RN-06).</p>
 */
public enum ReadbackAnswer {

	CONFIRM,
	CORRECT,
	REFUSE,
	NOT_UNDERSTOOD;

	private static final Set<String> CONFIRM_PHRASES = SpokenAnswer.phrases(
		"sí", "sí, son correctos", "son correctos", "correcto", "es correcto", "de acuerdo", "confirmo");

	private static final Set<String> CORRECT_PHRASES = SpokenAnswer.phrases(
		"no", "no, no son correctos", "no son correctos", "quiero cambiar algo", "hay un error");

	private static final Set<String> REFUSE_PHRASES = SpokenAnswer.phrases(
		"no quiero reservar", "cancelar", "ya no quiero");

	public static ReadbackAnswer classify(String recognisedText) {
		String answer = SpokenAnswer.normalize(recognisedText);
		if (REFUSE_PHRASES.contains(answer)) {
			return REFUSE;
		}
		if (CORRECT_PHRASES.contains(answer)) {
			return CORRECT;
		}
		if (CONFIRM_PHRASES.contains(answer)) {
			return CONFIRM;
		}
		return NOT_UNDERSTOOD;
	}
}
