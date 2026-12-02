package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SpanishNumberWordsTests {

	@Test
	void parsesUnitsAndTeens() {
		assertThat(SpanishNumberWords.parse("cuatro")).contains(4);
		assertThat(SpanishNumberWords.parse("once")).contains(11);
		assertThat(SpanishNumberWords.parse("dieciséis")).contains(16);
		assertThat(SpanishNumberWords.parse("diecinueve")).contains(19);
	}

	@Test
	void parsesTensAndCompounds() {
		assertThat(SpanishNumberWords.parse("veinte")).contains(20);
		assertThat(SpanishNumberWords.parse("veintiuno")).contains(21);
		assertThat(SpanishNumberWords.parse("treinta")).contains(30);
		assertThat(SpanishNumberWords.parse("treinta y uno")).contains(31);
		assertThat(SpanishNumberWords.parse("noventa y nueve")).contains(99);
	}

	@Test
	void parsesHundredsAndYears() {
		assertThat(SpanishNumberWords.parse("cien")).contains(100);
		assertThat(SpanishNumberWords.parse("ciento veinte")).contains(120);
		assertThat(SpanishNumberWords.parse("seiscientos treinta y cuatro")).contains(634);
		assertThat(SpanishNumberWords.parse("mil novecientos")).contains(1900);
		assertThat(SpanishNumberWords.parse("dos mil veintitrés")).contains(2023);
		assertThat(SpanishNumberWords.parse("dos mil treinta y tres")).contains(2033);
	}

	@Test
	void parsesDigitsDirectly() {
		assertThat(SpanishNumberWords.parse("4")).contains(4);
		assertThat(SpanishNumberWords.parse("2033")).contains(2033);
	}

	@Test
	void rejectsUnknownWords() {
		assertThat(SpanishNumberWords.parse("basura")).isEmpty();
		assertThat(SpanishNumberWords.parse(null)).isEmpty();
	}

	@Test
	void assemblesDigitSequences() {
		assertThat(SpanishNumberWords.parseDigitSequence("tres tres nueve")).contains("339");
		assertThat(SpanishNumberWords.parseDigitSequence(
			"seiscientos treinta y cuatro tres tres nueve ochocientos tres")).contains("634339803");
		assertThat(SpanishNumberWords.parseDigitSequence("6 1 2 3 4 5 6 7 8")).contains("612345678");
	}

	@Test
	void normalizesAccents() {
		assertThat(SpanishNumberWords.normalize("dieciséis")).isEqualTo("dieciseis");
		assertThat(SpanishNumberWords.normalize("veintidós")).isEqualTo("veintidos");
		assertThat(SpanishNumberWords.parse("veintidós")).contains(22);
	}
}
