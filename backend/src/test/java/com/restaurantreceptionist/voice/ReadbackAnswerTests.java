package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public class ReadbackAnswerTests {

	@ParameterizedTest
	@ValueSource(strings = {"sí", "Sí, son correctos.", "son correctos", "correcto", "es correcto", "de acuerdo", "confirmo"})
	void approvedConfirmationPhrasesConfirm(String speech) {
		assertThat(ReadbackAnswer.classify(speech)).isEqualTo(ReadbackAnswer.CONFIRM);
	}

	@ParameterizedTest
	@ValueSource(strings = {"no", "No, no son correctos.", "no son correctos", "quiero cambiar algo", "hay un error"})
	void approvedCorrectionPhrasesAskForCorrection(String speech) {
		assertThat(ReadbackAnswer.classify(speech)).isEqualTo(ReadbackAnswer.CORRECT);
	}

	@ParameterizedTest
	@ValueSource(strings = {"no quiero reservar", "Cancelar", "ya no quiero"})
	void approvedRefusalPhrasesRefuse(String speech) {
		assertThat(ReadbackAnswer.classify(speech)).isEqualTo(ReadbackAnswer.REFUSE);
	}

	@ParameterizedTest
	@ValueSource(strings = {"vale", "sí, pero la hora no", "no sé", "no sé si", "", "   "})
	void unapprovedPartialOrBlankAnswersAreNotUnderstood(String speech) {
		assertThat(ReadbackAnswer.classify(speech)).isEqualTo(ReadbackAnswer.NOT_UNDERSTOOD);
	}
}
