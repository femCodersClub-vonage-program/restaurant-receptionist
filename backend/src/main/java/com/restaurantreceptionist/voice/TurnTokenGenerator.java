package com.restaurantreceptionist.voice;

import java.util.UUID;

import org.springframework.stereotype.Component;

@Component
public class TurnTokenGenerator {

	public String newToken() {
		return UUID.randomUUID().toString();
	}
}
