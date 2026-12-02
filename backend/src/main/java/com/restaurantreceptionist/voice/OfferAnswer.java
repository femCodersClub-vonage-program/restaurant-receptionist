package com.restaurantreceptionist.voice;

import java.util.Set;

/**
 * The caller's answer to the RN-02 offer of the other service on the same date.
 *
 * <p>The whole normalised utterance must match an approved phrase. A partial, mixed, or unknown answer is {@link #NOT_UNDERSTOOD}: it consumes an attempt and never persists a reservation (RN-06).</p>
 */
public enum OfferAnswer {

	ACCEPT,
	DECLINE,
	REFUSE,
	NOT_UNDERSTOOD;

	private static final Set<String> ACCEPT_PHRASES = SpokenAnswer.phrases(
		"sí", "sí, de acuerdo", "de acuerdo", "acepto", "me parece bien");

	private static final Set<String> DECLINE_PHRASES = SpokenAnswer.phrases(
		"no", "no, gracias", "prefiero otra fecha");

	private static final Set<String> REFUSE_PHRASES = SpokenAnswer.phrases(
		"no quiero reservar", "cancelar", "ya no quiero");

	public static OfferAnswer classify(String recognisedText) {
		String answer = SpokenAnswer.normalize(recognisedText);
		if (REFUSE_PHRASES.contains(answer)) {
			return REFUSE;
		}
		if (DECLINE_PHRASES.contains(answer)) {
			return DECLINE;
		}
		if (ACCEPT_PHRASES.contains(answer)) {
			return ACCEPT;
		}
		return NOT_UNDERSTOOD;
	}
}
