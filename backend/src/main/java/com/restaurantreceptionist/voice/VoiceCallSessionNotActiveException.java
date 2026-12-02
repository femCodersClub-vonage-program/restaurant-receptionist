package com.restaurantreceptionist.voice;

public class VoiceCallSessionNotActiveException extends RuntimeException {
	public VoiceCallSessionNotActiveException(String uuid) {

		super("Voice call session is no longer active for uuid: " + uuid);
	}
}
