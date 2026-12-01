package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TechnicalFailureActionTests {

	@Test
	void firstFailureRepeatsStep() {
		assertThat(TechnicalFailureAction.after(false)).isEqualTo(TechnicalFailureAction.REPEAT_STEP);
	}

	@Test
	void secondConsecutiveFailureEndsCall() {
		assertThat(TechnicalFailureAction.after(true)).isEqualTo(TechnicalFailureAction.END_CALL);
	}
}
