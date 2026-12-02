package com.restaurantreceptionist.voice;

public sealed interface CaptureResult {

	record Prompt(String text) implements CaptureResult {
	}

	record SummaryReady() implements CaptureResult {
	}

	record CapacityShortage() implements CaptureResult {
	}

	record EndedWithoutReservation(String text) implements CaptureResult {
	}

	record Completed(String text) implements CaptureResult {
	}
}
