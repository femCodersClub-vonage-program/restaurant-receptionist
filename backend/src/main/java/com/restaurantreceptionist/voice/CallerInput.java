package com.restaurantreceptionist.voice;

import java.util.Comparator;
import java.util.List;

public sealed interface CallerInput {

	record Speech(String text) implements CallerInput {
	}

	record NoInput() implements CallerInput {
	}

	record ProviderError() implements CallerInput {
	}

	static CallerInput from(InputRequest.Speech speech) {
		List<InputRequest.Result> results = speech.results();
		if (results != null && !results.isEmpty()) {
			return new Speech(highestConfidenceText(results));
		}
		if (speech.error() != null && !speech.error().isBlank()) {
			return new ProviderError();
		}
		return new NoInput();
	}

	private static String highestConfidenceText(List<InputRequest.Result> results) {
		return results.stream()
			.max(Comparator.comparingDouble(result -> result.confidence() == null ? 0.0 : result.confidence()))
			.map(InputRequest.Result::text)
			.orElse("");
	}
}
