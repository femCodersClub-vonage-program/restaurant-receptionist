package com.restaurantreceptionist.voice;

/**
 * The reason the guided capture resumes, used as the handoff signal between the
 * confirmation flow and the guided capture flow.
 */
public enum CapturePurpose {

	INITIAL,
	ALTERNATIVE_TIME,
	ALTERNATIVE_DATE,
	CORRECTION
}
