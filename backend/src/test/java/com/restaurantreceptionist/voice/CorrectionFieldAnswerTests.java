package com.restaurantreceptionist.voice;

import com.restaurantreceptionist.reservations.ReservationField;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class CorrectionFieldAnswerTests {

	@ParameterizedTest
	@CsvSource({
		"La fecha., RESERVATION_DATE",
		"el día, RESERVATION_DATE",
		"la hora, ARRIVAL_TIME",
		"el número de personas, PARTY_SIZE",
		"el nombre, FIRST_NAME",
		"los apellidos, LAST_NAME",
		"el número de teléfono, PHONE_NUMBER",
		"telefono, PHONE_NUMBER"
	})
	void approvedPhrasesSelectOneField(String speech, ReservationField expected) {
		assertThat(CorrectionFieldAnswer.classify(speech)).contains(expected);
	}

	@ParameterizedTest
	@ValueSource(strings = {"el número", "nombre y apellidos", "la fecha y la hora", "todo", "no sé", "", "   "})
	void ambiguousMultiFieldOrUnknownAnswersSelectNothing(String speech) {
		assertThat(CorrectionFieldAnswer.classify(speech)).isEmpty();
	}
}
