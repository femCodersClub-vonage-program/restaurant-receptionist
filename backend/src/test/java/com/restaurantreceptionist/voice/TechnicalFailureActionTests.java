package com.restaurantreceptionist.voice;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class TechnicalFailureActionTests {

	@Test
	void firstTechnicalFailureRepeatsTheStep() {
		assertThat(TechnicalFailureAction.after(0)).isEqualTo(TechnicalFailureAction.REPEAT_STEP);
	}

	@ParameterizedTest
	@ValueSource(ints = { 1, 2 })
	void secondConsecutiveTechnicalFailureEndsTheCall(int previousFailures) {
		assertThat(TechnicalFailureAction.after(previousFailures))
			.isEqualTo(TechnicalFailureAction.END_CALL);
	}

	@Test
	void rejectsNegativeFailureCount() {
		assertThatIllegalArgumentException().isThrownBy(() ->
			TechnicalFailureAction.after(-1));
	}
}
