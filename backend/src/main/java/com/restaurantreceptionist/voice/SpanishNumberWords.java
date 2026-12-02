package com.restaurantreceptionist.voice;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

public final class SpanishNumberWords {

	private static final Map<String, Integer> UNITS = Map.ofEntries(
		Map.entry("cero", 0), Map.entry("uno", 1), Map.entry("dos", 2), Map.entry("tres", 3),
		Map.entry("cuatro", 4), Map.entry("cinco", 5), Map.entry("seis", 6), Map.entry("siete", 7),
		Map.entry("ocho", 8), Map.entry("nueve", 9), Map.entry("diez", 10), Map.entry("once", 11),
		Map.entry("doce", 12), Map.entry("trece", 13), Map.entry("catorce", 14), Map.entry("quince", 15));

	private static final Map<String, Integer> TENS = Map.ofEntries(
		Map.entry("veinte", 20), Map.entry("treinta", 30), Map.entry("cuarenta", 40),
		Map.entry("cincuenta", 50), Map.entry("sesenta", 60), Map.entry("setenta", 70),
		Map.entry("ochenta", 80), Map.entry("noventa", 90));

	private static final Map<String, Integer> COMPOUND = Map.ofEntries(
		Map.entry("dieciseis", 16), Map.entry("diecisiete", 17), Map.entry("dieciocho", 18),
		Map.entry("diecinueve", 19), Map.entry("veintiuno", 21), Map.entry("veintidos", 22),
		Map.entry("veintitres", 23), Map.entry("veinticuatro", 24), Map.entry("veinticinco", 25),
		Map.entry("veintiseis", 26), Map.entry("veintisiete", 27), Map.entry("veintiocho", 28),
		Map.entry("veintinueve", 29));

	private static final Map<String, Integer> HUNDREDS = Map.ofEntries(
		Map.entry("cien", 100), Map.entry("ciento", 100), Map.entry("doscientos", 200),
		Map.entry("trescientos", 300), Map.entry("cuatrocientos", 400), Map.entry("quinientos", 500),
		Map.entry("seiscientos", 600), Map.entry("setecientos", 700), Map.entry("ochocientos", 800),
		Map.entry("novecientos", 900));

	private static final Map<String, Integer> SINGLE = singleMap();

	private SpanishNumberWords() {
	}

	/**
	 * Lowercases and strips diacritics so accent variants ("dieciséis"/"dieciseis")
	 * collapse to the same token.
	 */
	public static String normalize(String text) {
		String value = text == null ? "" : text.toLowerCase(Locale.ROOT);
		value = Normalizer.normalize(value, Normalizer.Form.NFD);
		return value.replaceAll("\\p{M}+", "").strip();
	}

	/**
	 * Parses a single spoken number, for example "cuatro", "treinta y uno",
	 * "seiscientos treinta y cuatro", or "dos mil veintitres".
	 */
	public static Optional<Integer> parse(String text) {
		String value = normalize(text);
		if (value.isBlank()) {
			return Optional.empty();
		}
		try {
			return Optional.of(Integer.parseInt(value.replaceAll("\\s", "")));
		} catch (NumberFormatException ignored) {
			// fall through to word parsing
		}
		List<String> tokens = withoutConjunction(value);
		if (tokens.isEmpty()) {
			return Optional.empty();
		}
		int mil = tokens.indexOf("mil");
		if (mil >= 0) {
			int thousands = mil == 0 ? 1 : parseBelow1000(tokens.subList(0, mil)).orElse(-1);
			int remainder = mil + 1 < tokens.size()
				? parseBelow1000(tokens.subList(mil + 1, tokens.size())).orElse(-1)
				: 0;
			if (thousands < 0 || remainder < 0) {
				return Optional.empty();
			}
			return Optional.of(thousands * 1000 + remainder);
		}
		return parseBelow1000(tokens);
	}

	/**
	 * Parses a phone number spoken as a sequence of number words and digit
	 * groups, for example "seiscientos treinta y cuatro tres tres nueve
	 * ochocientos tres", returning the assembled digit string.
	 */
	public static Optional<String> parseDigitSequence(String text) {
		String value = normalize(text);
		if (value.isBlank()) {
			return Optional.empty();
		}
		String[] tokens = value.split("\\s+");
		StringBuilder digits = new StringBuilder();
		int i = 0;
		while (i < tokens.length) {
			if ("y".equals(tokens[i])) {
				i++;
				continue;
			}
			Integer singleDigit = parseInt(tokens[i]);
			if (singleDigit != null) {
				digits.append(singleDigit);
				i++;
				continue;
			}
			int[] number = readNumber(tokens, i);
			if (number == null) {
				return Optional.empty();
			}
			digits.append(number[0]);
			i = number[1];
		}
		return digits.length() == 0 ? Optional.empty() : Optional.of(digits.toString());
	}

	private static Optional<Integer> parseBelow1000(List<String> tokens) {
		if (tokens.isEmpty()) {
			return Optional.of(0);
		}
		if (tokens.size() == 1) {
			Integer value = SINGLE.get(tokens.get(0));
			return value == null ? Optional.empty() : Optional.of(value);
		}
		int total = 0;
		int index = 0;
		Integer hundred = HUNDREDS.get(tokens.get(0));
		if (hundred != null) {
			total += hundred;
			index = 1;
		}
		List<String> rest = tokens.subList(index, tokens.size());
		if (rest.isEmpty()) {
			return Optional.of(total);
		}
		if (rest.size() == 1) {
			Integer value = SINGLE.get(rest.get(0));
			return value == null ? Optional.empty() : Optional.of(total + value);
		}
		if (rest.size() == 2) {
			Integer tens = tensValue(rest.get(0));
			Integer unit = UNITS.get(rest.get(1));
			if (tens == null || unit == null) {
				return Optional.empty();
			}
			return Optional.of(total + tens + unit);
		}
		return Optional.empty();
	}

	private static int[] readNumber(String[] tokens, int index) {
		int value = 0;
		boolean any = false;
		Integer hundred = HUNDREDS.get(tokens[index]);
		if (hundred != null) {
			value += hundred;
			index++;
			any = true;
		}
		if (index < tokens.length) {
			Integer tens = TENS.get(tokens[index]);
			if (tens != null) {
				value += tens;
				index++;
				any = true;
				if (index < tokens.length && "y".equals(tokens[index])) {
					index++;
				}
				if (index < tokens.length) {
					Integer unit = UNITS.get(tokens[index]);
					if (unit != null) {
						value += unit;
						index++;
					}
				}
			} else if (any) {
				Integer unit = UNITS.get(tokens[index]);
				if (unit != null) {
					value += unit;
					index++;
				}
			}
		}
		if (!any) {
			Integer single = SINGLE.get(tokens[index]);
			if (single == null) {
				return null;
			}
			value = single;
			index++;
		}
		return new int[] { value, index };
	}

	private static List<String> withoutConjunction(String value) {
		List<String> tokens = new ArrayList<>(Arrays.asList(value.split("\\s+")));
		tokens.removeIf(token -> "y".equals(token));
		return tokens;
	}

	private static Integer tensValue(String token) {
		Integer tens = TENS.get(token);
		if (tens != null) {
			return tens;
		}
		return "diez".equals(token) ? 10 : null;
	}

	private static Integer parseInt(String token) {
		try {
			return Integer.valueOf(token);
		} catch (NumberFormatException ignored) {
			return null;
		}
	}

	private static Map<String, Integer> singleMap() {
		Map<String, Integer> all = new java.util.HashMap<>();
		all.putAll(UNITS);
		all.putAll(TENS);
		all.putAll(COMPOUND);
		all.putAll(HUNDREDS);
		all.put("mil", 1000);
		return Map.copyOf(all);
	}
}
