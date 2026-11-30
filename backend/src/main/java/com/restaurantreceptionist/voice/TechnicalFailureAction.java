package com.restaurantreceptionist.voice;

public enum TechnicalFailureAction {

	REPEAT_STEP,
	END_CALL;

	public static TechnicalFailureAction after(int consecutiveTechnicalFailures) {
		return consecutiveTechnicalFailures >= 2 ? END_CALL : REPEAT_STEP;
	}
}
