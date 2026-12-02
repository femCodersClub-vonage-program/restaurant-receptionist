package com.restaurantreceptionist.voice;

import com.restaurantreceptionist.reservations.ReservationField;

import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The field the caller wants to change after rejecting the readback (RN-04).
 *
 * <p>The whole normalised utterance must match an approved phrase for exactly one field. An unknown, ambiguous ("el número"), or multi-field answer is empty: it consumes an attempt and the question is repeated.</p>
 */
final class CorrectionFieldAnswer {

	private static final Map<String, ReservationField> FIELDS_BY_PHRASE = Stream.of(
		field(ReservationField.RESERVATION_DATE, "la fecha", "fecha", "el día", "día"),
		field(ReservationField.ARRIVAL_TIME, "la hora", "hora"),
		field(ReservationField.PARTY_SIZE, "el número de personas", "número de personas", "las personas", "personas"),
		field(ReservationField.FIRST_NAME, "el nombre", "nombre"),
		field(ReservationField.LAST_NAME, "los apellidos", "apellidos", "el apellido", "apellido"),
		field(ReservationField.PHONE_NUMBER, "el teléfono", "teléfono", "el número de teléfono", "número de teléfono")).flatMap(Function.identity())
		.collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));

	private CorrectionFieldAnswer() {
	}

	static Optional<ReservationField> classify(String recognisedText) {
		return Optional.ofNullable(FIELDS_BY_PHRASE.get(SpokenAnswer.normalize(recognisedText)));
	}

	private static Stream<Map.Entry<String, ReservationField>> field(ReservationField field, String... phrases) {
		return SpokenAnswer.phrases(phrases).stream().map(phrase -> Map.entry(phrase, field));
	}
}
