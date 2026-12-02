package com.restaurantreceptionist.reservations;

import java.util.Optional;


public final class SpanishPhoneNumber {

	private SpanishPhoneNumber() {
	}

	public static Optional<String> normalize(String phoneNumber) {
		if (phoneNumber == null) {
			return Optional.empty();
		}
		String compact = phoneNumber.strip().replace(" ", "").replace("-", "");
		String nationalNumber = compact.startsWith("+34") ? compact.substring(3) : compact;
		if (!nationalNumber.matches("[6-9]\\d{8}")) {
			return Optional.empty();
		}
		return Optional.of("+34" + nationalNumber);
	}
}
