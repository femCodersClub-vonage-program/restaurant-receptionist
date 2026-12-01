package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public class OfferAnswerTests {

	@ParameterizedTest
	@ValueSource(strings = {"sí", "Sí, de acuerdo.", "de acuerdo", "acepto", "me parece bien"})
	void approvedAcceptancePhrasesAccept(String speech) {
		assertThat(OfferAnswer.classify(speech)).isEqualTo(OfferAnswer.ACCEPT);
	}

	@ParameterizedTest
	@ValueSource(strings = {"no", "No, gracias.", "prefiero otra fecha"})
	void approvedDeclinePhrasesDecline(String speech) {
		assertThat(OfferAnswer.classify(speech)).isEqualTo(OfferAnswer.DECLINE);
	}

	@ParameterizedTest
	@ValueSource(strings = {"no quiero reservar", "Cancelar", "ya no quiero"})
	void approvedRefusalPhrasesRefuse(String speech) {
		assertThat(OfferAnswer.classify(speech)).isEqualTo(OfferAnswer.REFUSE);
	}

	@ParameterizedTest
	@ValueSource(strings = {"son correctos", "confirmo", "es correcto", "hay un error"})
	void readbackPhrasesDoNotAnswerTheOffer(String speech) {
		assertThat(OfferAnswer.classify(speech)).isEqualTo(OfferAnswer.NOT_UNDERSTOOD);
	}

	@ParameterizedTest
	@ValueSource(strings = {"valie", "sí, pero más tarde", "no sé", "", "   "})
	void unapprovedPartialOrBlankAnswersAreNotUnderstood(String speech) {
		assertThat(OfferAnswer.classify(speech)).isEqualTo(OfferAnswer.NOT_UNDERSTOOD);
	}
}
