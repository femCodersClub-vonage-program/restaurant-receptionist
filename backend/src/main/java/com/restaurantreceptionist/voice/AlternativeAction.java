package com.restaurantreceptionist.voice;

/**
 * What the call does when the requested service cannot fit the party (RN-02).
 *
 * <p>The other service on the same date is offered once per date. Switching services does not consume an alternative date; the caller may propose at most two alternative dates after the initial one. When no option remains, the call ends without a reservation.</p>
 */
public enum AlternativeAction {

	OFFER_OTHER_SERVICE,
	ASK_FOR_ANOTHER_DATE,
	END_CALL;

	public static final int MAX_ALTERNATIVE_DATES = 2;

	public static AlternativeAction next(boolean otherServiceAvailable, boolean otherServiceAlreadyOffered, int alternativeDatesUsed) {
		if (alternativeDatesUsed < 0) {
			throw new IllegalArgumentException("alternativeDatesUsed must not be negative");
		}
		if (otherServiceAvailable && !otherServiceAlreadyOffered) {
			return OFFER_OTHER_SERVICE;
		}
		if (alternativeDatesUsed < MAX_ALTERNATIVE_DATES) {
			return ASK_FOR_ANOTHER_DATE;
		}
		return END_CALL;
	}
}
