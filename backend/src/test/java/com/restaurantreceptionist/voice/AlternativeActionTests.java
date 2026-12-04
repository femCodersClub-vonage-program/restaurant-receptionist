package com.restaurantreceptionist.voice;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class AlternativeActionTests {

	@ParameterizedTest
	@ValueSource(ints = {0, 1, 2})
	void offersOtherServiceWhenItFitsAndWasNotOfferedYet(int alternativeDatesUsed) {
		assertThat(AlternativeAction.next(true, false, alternativeDatesUsed))
			.isEqualTo(AlternativeAction.OFFER_OTHER_SERVICE);
	}

	@ParameterizedTest
	@ValueSource(ints = {0, 1})
	void asksForAnotherDateWhenOtherServiceIsFull(int alternativeDatesUsed) {
		assertThat(AlternativeAction.next(false, false, alternativeDatesUsed))
			.isEqualTo(AlternativeAction.ASK_FOR_ANOTHER_DATE);
	}

	@ParameterizedTest
	@ValueSource(ints = {0, 1})
	void asksForAnotherDateWhenOtherServiceWasAlreadyOffered(int alternativeDatesUsed) {
		assertThat(AlternativeAction.next(true, true, alternativeDatesUsed))
			.isEqualTo(AlternativeAction.ASK_FOR_ANOTHER_DATE);
	}

	@Test
	void endsCallWhenOtherServiceIsFullAndNoAlternativeDatesRemain() {
		assertThat(AlternativeAction.next(false, false, 2)).isEqualTo(AlternativeAction.END_CALL);
	}

	@Test
	void endsCallInsteadOfOfferingTheSameServiceTwice() {
		assertThat(AlternativeAction.next(true, true, 2)).isEqualTo(AlternativeAction.END_CALL);
	}

	@Test
	void treatsMoreThanTheMaximumAsNoAlternativeDatesRemaining() {
		assertThat(AlternativeAction.next(false, false, 3)).isEqualTo(AlternativeAction.END_CALL);
	}

	@Test
	void rejectsNegativeAlternativeDatesUsed() {
		assertThatIllegalArgumentException().isThrownBy(() -> AlternativeAction.next(true, false, -1));
	}
}
