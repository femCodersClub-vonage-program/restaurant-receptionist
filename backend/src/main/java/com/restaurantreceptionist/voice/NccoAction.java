package com.restaurantreceptionist.voice;

import java.util.List;

public sealed interface NccoAction {

	record Talk(String action, String text, String language) implements NccoAction {
		public Talk(String text, String language) {
			this("talk", text, language);
		}
	}

	record Input(String action, List<String> type, List<String> eventUrl, String eventMethod, Speech speech) implements NccoAction {
		public Input(List<String> type, List<String> eventUrl, String eventMethod, Speech speech) {
			this("input", type, eventUrl, eventMethod, speech);
		}
	}
}
