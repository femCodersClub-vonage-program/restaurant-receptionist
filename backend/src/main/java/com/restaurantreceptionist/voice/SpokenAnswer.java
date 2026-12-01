package com.restaurantreceptionist.voice;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Normalises recognised speech so a whole answer can be compared with an approved phrase list.
 *
 * <p>Lowercases, removes accents and punctuation (including "¿" and "¡"), and collapses whitespace, so "Sí." and "si" are the same answer.</p>
 */
final class SpokenAnswer {

	private SpokenAnswer() {
	}

	static String normalize(String text) {
		Objects.requireNonNull(text, "text must not be null");
		String withoutAccents = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
			.replaceAll("\\p{M}", "");
		return withoutAccents.replaceAll("[^\\p{L}\\p{N}\\s]", "")
			.replaceAll("\\s+", " ")
			.strip();
	}

	static Set<String> phrases(String... approvedPhrases) {
		return Arrays.stream(approvedPhrases)
			.map(SpokenAnswer::normalize)
			.collect(Collectors.toUnmodifiableSet());
	}
}
