package com.restaurantreceptionist.voice;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class ConfirmationFlowMessageTests {

	@ParameterizedTest
	@EnumSource(ConfirmationFlowMessage.class)
	void noMessagePromisesAnSms(ConfirmationFlowMessage message) {
		assertThat(message.text().toLowerCase(Locale.ROOT)).doesNotContain("sms", "mensaje");
	}

	@ParameterizedTest
	@EnumSource(value = ConfirmationFlowMessage.class, names = "CONFIRMED", mode = EnumSource.Mode.EXCLUDE)
	void onlyTheConfirmedMessageStatesThatAReservationExists(ConfirmationFlowMessage message) {
		assertThat(message.text().toLowerCase(Locale.ROOT)).doesNotContain("confirmad", "queda reservad");
	}

	@ParameterizedTest
	@EnumSource(value = ConfirmationFlowMessage.class, names = { "REFUSED", "NO_ALTERNATIVE_LEFT", "CORRECTIONS_EXHAUSTED" })
	void callEndingMessagesStateThatNoReservationWasMade(ConfirmationFlowMessage message) {
		assertThat(message.text()).contains("ninguna reserva");
	}

	@ParameterizedTest
	@ValueSource(strings = { "la fecha", "la hora", "el número de personas", "el nombre", "los apellidos", "el teléfono" })
	void everyOptionInTheCorrectionQuestionIsRecognised(String option) {
		assertThat(ConfirmationFlowMessage.ASK_CORRECTION_FIELD.text()).contains(option);
		assertThat(CorrectionFieldAnswer.classify(option)).isPresent();
	}

	@Test
	void anotherDateDoesNotClaimTheDateIsFull() {
		assertThat(ConfirmationFlowMessage.ANOTHER_DATE.text().toLowerCase(Locale.ROOT))
			.doesNotContain("no tenemos", "complet", "lleno");
	}
}
