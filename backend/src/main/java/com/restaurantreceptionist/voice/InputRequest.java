package com.restaurantreceptionist.voice;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record InputRequest(
	String uuid,
	@JsonProperty("conversation_uuid") String conversationUuid,
	Speech speech,
	String timestamp
) {

	public record Speech(
		List<Result> results,
		@JsonProperty("timeout_reason") String timeoutReason,
		String error
	) {
	}

	public record Result(String text, Double confidence) {
	}
}
