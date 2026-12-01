package com.restaurantreceptionist.voice;

public enum TechnicalFailureAction {

	REPEAT_STEP,
	END_CALL;

	public static TechnicalFailureAction after(boolean isTechnicalFailuresAtMax) {
		return isTechnicalFailuresAtMax ? END_CALL : REPEAT_STEP;
	}
}
