package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

public class SpokenAnswerTests {

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
		"¿Sí?|si",
		"'  Sí,   son correctos. '|si son correctos",
		"¡De ACUERDO!|de acuerdo"
	})
	void normalizesCaseAccentsPunctuationAndWhitespace(String recognised, String expected) {

		assertThat(SpokenAnswer.normalize(recognised)).isEqualTo(expected);
	}

	@Test
	void phrasesAreNomalisedEquivalentSpellingsCollapse() {
		assertThat(SpokenAnswer.phrases("Sí.", "si")).containsExactly("si");
	}

	@Test
	void normalizeRejectsNullText() {
		assertThatNullPointerException().isThrownBy(() -> SpokenAnswer.normalize(null));
	}
}
