package com.restaurantreceptionist.voice;

import java.util.List;

import org.springframework.stereotype.Component;

import com.restaurantreceptionist.config.VoiceProperties;

@Component
public class NccoBuilder {

	private static final String SPEECH_LANGUAGE = "es-ES";
	private static final int START_TIMEOUT = 10;
	private static final double END_ON_SILENCE = 2.0;
	private static final int MAX_DURATION = 60;
	private static final String INPUT_PATH = "/api/webhooks/vonage/voice/input/";
	private static final String GREETING =
		"Le damos la bienvenida a Restaurant Receptionist. Este servicio le permite hacer una reserva por teléfono.";

	private final String callbackBaseUrl;

	public NccoBuilder(VoiceProperties properties) {
		this.callbackBaseUrl = properties.callbackBaseUrl();
	}

	public List<NccoAction> prompt(String text, String turnId) {
		NccoAction.Talk talk = new NccoAction.Talk(text, SPEECH_LANGUAGE);
		NccoAction.Input input = new NccoAction.Input(
			List.of("speech"),
			List.of(callbackBaseUrl + INPUT_PATH + turnId),
			"POST",
			new Speech(SPEECH_LANGUAGE, START_TIMEOUT, END_ON_SILENCE, MAX_DURATION));
		return List.of(talk, input);
	}

	public List<NccoAction> terminal(String text) {
		return List.of(new NccoAction.Talk(text, SPEECH_LANGUAGE));
	}

	public NccoAction greeting() {
		return new NccoAction.Talk(GREETING, SPEECH_LANGUAGE);
	}
}
