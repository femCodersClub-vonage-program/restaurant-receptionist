package com.restaurantreceptionist.voice;


public sealed interface CallerInput {

	record Speech(String text) implements CallerInput {
	}

	record NoInput() implements CallerInput {
	}

	record ProviderError() implements CallerInput {
	}
}
