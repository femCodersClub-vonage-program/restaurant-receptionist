package com.restaurantreceptionist.voice;

public enum TechnicalFailureAction {

	REPEAT_STEP,
	END_CALL;

	public static TechnicalFailureAction after(int previousConsecutiveFailures) {
		if (previousConsecutiveFailures < 0) {
			throw new IllegalArgumentException("previousConsecutiveFailures must not be negative");
		}
		return previousConsecutiveFailures == 0 ? REPEAT_STEP : END_CALL;
	}
}
