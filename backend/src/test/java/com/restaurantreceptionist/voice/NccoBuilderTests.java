package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.restaurantreceptionist.config.VoiceProperties;

class NccoBuilderTests {

	private static final String BASE_URL = "http://localhost:8080";

	private final NccoBuilder builder = new NccoBuilder(new VoiceProperties(
		Duration.ofMinutes(20), Duration.ofDays(30), 100, BASE_URL));

	@Test
	void promptBuildsTalkFollowedByInput() {
		List<NccoAction> ncco = builder.prompt("¿Para qué día le gustaría reservar?", "turn-1");

		assertThat(ncco).hasSize(2);
		assertThat(ncco.get(0)).isEqualTo(new NccoAction.Talk("¿Para qué día le gustaría reservar?", "es-ES"));
		assertThat(ncco.get(1)).isEqualTo(new NccoAction.Input(
			List.of("speech"),
			List.of(BASE_URL + "/api/webhooks/vonage/voice/input/turn-1"),
			"POST",
			new Speech("es-ES", 10, 2.0, 60)));
	}

	@Test
	void terminalBuildsSingleTalkAction() {
		List<NccoAction> ncco = builder.terminal("Lo sentimos, no le hemos entendido.");

		assertThat(ncco).hasSize(1);
		assertThat(ncco.get(0)).isEqualTo(new NccoAction.Talk("Lo sentimos, no le hemos entendido.", "es-ES"));
	}
}
