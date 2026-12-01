package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class CallerInputTests {

	@Test
	void mapsHighestConfidenceResultToSpeech() {
		InputRequest.Speech speech = new InputRequest.Speech(
			List.of(
				new InputRequest.Result("primera", 0.4),
				new InputRequest.Result("mañana", 0.9)),
			"end_on_silence_timeout",
			null);

		assertThat(CallerInput.from(speech)).isEqualTo(new CallerInput.Speech("mañana"));
	}

	@Test
	void mapsEmptyResultsWithErrorToProviderError() {
		InputRequest.Speech speech = new InputRequest.Speech(List.of(), null, "ERR1: Failed to analyze audio");

		assertThat(CallerInput.from(speech)).isEqualTo(new CallerInput.ProviderError());
	}

	@Test
	void mapsEmptyResultsWithoutErrorToNoInput() {
		InputRequest.Speech speech = new InputRequest.Speech(List.of(), "start_timeout", null);

		assertThat(CallerInput.from(speech)).isEqualTo(new CallerInput.NoInput());
	}
}
