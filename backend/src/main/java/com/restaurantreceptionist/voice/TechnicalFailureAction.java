package com.restaurantreceptionist.voice;

/**
 * What the call does after a backend or provider failure.
 *
 * <p>The current step is repeated once after a technical failure; a second consecutive technical failure ends the call. The caller resets the count when the step progresses successfully. Technical failures never consume the caller's RN-05 input attempts.</p>
 */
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
