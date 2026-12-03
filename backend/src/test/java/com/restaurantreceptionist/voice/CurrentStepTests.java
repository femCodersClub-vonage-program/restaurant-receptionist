package com.restaurantreceptionist.voice;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class CurrentStepTests {

	@ParameterizedTest
	@EnumSource(value = CurrentStep.class, names = {
		"FINAL_CONFIRMATION", "OFFERING_SAME_DATE_SERVICE", "CORRECTION_FIELD"
	})
	void confirmationFlowStepsHaveNoCapturePrompt(CurrentStep step) {
		assertThatIllegalStateException().isThrownBy(step::getPrompt);
	}
}
