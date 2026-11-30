package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TechnicalFailureActionTests {

	@Test
	void firstFailureRepeatsStep() {
		assertThat(TechnicalFailureAction.after(0)).isEqualTo(TechnicalFailureAction.REPEAT_STEP);
		assertThat(TechnicalFailureAction.after(1)).isEqualTo(TechnicalFailureAction.REPEAT_STEP);
	}

	@Test
	void secondConsecutiveFailureEndsCall() {
		assertThat(TechnicalFailureAction.after(2)).isEqualTo(TechnicalFailureAction.END_CALL);
		assertThat(TechnicalFailureAction.after(5)).isEqualTo(TechnicalFailureAction.END_CALL);
	}
}
