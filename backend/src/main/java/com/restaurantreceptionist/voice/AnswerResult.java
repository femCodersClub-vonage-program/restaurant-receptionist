package com.restaurantreceptionist.voice;

public sealed interface AnswerResult {

	record Opened(VoiceCallSession session) implements AnswerResult {
	}

	record AlreadyTerminal() implements AnswerResult {
	}
}
