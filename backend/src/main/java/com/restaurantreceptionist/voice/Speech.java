package com.restaurantreceptionist.voice;

public record Speech(String language, int startTimeout, double endOnSilence, int maxDuration) {
}
