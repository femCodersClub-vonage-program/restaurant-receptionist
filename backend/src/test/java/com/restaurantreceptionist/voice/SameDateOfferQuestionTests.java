package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import com.restaurantreceptionist.reservations.DiningSession;

import org.junit.jupiter.api.Test;

class SameDateOfferQuestionTests {

	@Test
	void offersDinnerWhenLunchIsFull() {
		assertThat(SameDateOfferQuestion.text(DiningSession.LUNCH, 4)).isEqualTo(
			"Lo sentimos, para la comida de ese día no tenemos sitio para 4 personas, pero sí para la cena. ¿Quiere reservar para la cena?");
	}

	@Test
	void offersLunchWhenDinnerIsFull() {
		assertThat(SameDateOfferQuestion.text(DiningSession.DINNER, 4)).isEqualTo(
			"Lo sentimos, para la cena de ese día no tenemos sitio para 4 personas, pero sí para la comida. ¿Quiere reservar para la comida?");
	}

	@Test
	void usesSingularForOneGuest() {
		assertThat(SameDateOfferQuestion.text(DiningSession.LUNCH, 1)).contains("no tenemos sitio para 1 persona,");
	}

	@Test
	void neverStatesThatAReservationIsMade() {
		assertThat(SameDateOfferQuestion.text(DiningSession.LUNCH, 2)).doesNotContain("confirmad", "reservado");
	}

	@Test
	void rejectsNullService() {
		assertThatNullPointerException().isThrownBy(() -> SameDateOfferQuestion.text(null, 2));
	}
}
