package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class TurnTokenGeneratorTests {

	private final TurnTokenGenerator generator = new TurnTokenGenerator();

	@Test
	void newTokenReturnsUuid() {
		String token = generator.newToken();

		assertThatNoException().isThrownBy(() -> UUID.fromString(token));
		assertThat(token).hasSize(36);
	}

	@Test
	void newTokenProducesDistinctValues() {
		assertThat(generator.newToken()).isNotEqualTo(generator.newToken());
	}
}
