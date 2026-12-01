package com.restaurantreceptionist.voice;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.restaurantreceptionist.notifications.SmsEligibility;

/**
 * Parses spoken Spanish answers into typed values. Pure helpers with no
 * dependencies so they can be unit-tested in isolation.
 *
 * <p>Exact wording and number-word coverage are provisional MVP choices; the
 * recognized vocabulary is deliberately small and is not a provider contract.</p>
 */
public final class CaptureParsers {

	private static final DateTimeFormatter SLASH_DATE = DateTimeFormatter.ofPattern("d/M/uuuu");

	private static final Pattern CLOCK_PATTERN = Pattern.compile("(\\d{1,2})\\D+(\\d{1,2})");

	private static final Map<String, Integer> MONTHS = Map.ofEntries(
		Map.entry("enero", 1), Map.entry("febrero", 2), Map.entry("marzo", 3), Map.entry("abril", 4),
		Map.entry("mayo", 5), Map.entry("junio", 6), Map.entry("julio", 7), Map.entry("agosto", 8),
		Map.entry("septiembre", 9), Map.entry("setiembre", 9), Map.entry("octubre", 10),
		Map.entry("noviembre", 11), Map.entry("diciembre", 12));

	private static final Set<String> WEEKDAYS = Set.of(
		"lunes", "martes", "miercoles", "jueves", "viernes", "sabado", "domingo");

	private CaptureParsers() {
	}

	public static Optional<LocalDate> parseDate(String text, LocalDate today) {
		String value = SpanishNumberWords.normalize(text);
		if (value.isBlank()) {
			return Optional.empty();
		}
		if ("hoy".equals(value)) {
			return Optional.of(today);
		}
		if ("manana".equals(value)) {
			return Optional.of(today.plusDays(1));
		}
		try {
			return Optional.of(LocalDate.parse(value));
		} catch (DateTimeParseException ignored) {
			// fall through
		}
		try {
			return Optional.of(LocalDate.parse(value, SLASH_DATE));
		} catch (DateTimeParseException ignored) {
			// fall through
		}
		return parseDayMonthYear(value, today);
	}

	/**
	 * Whether the answer is a weekday phrase ("este lunes") that RN-03 says to
	 * turn back into a concrete date rather than interpret.
	 */
	public static boolean isWeekdayPhrase(String text) {
		String value = SpanishNumberWords.normalize(text);
		for (String token : value.split("\\s+")) {
			if (WEEKDAYS.contains(token)) {
				return true;
			}
		}
		return false;
	}

	public static Optional<LocalTime> parseTime(String text) {
		String value = SpanishNumberWords.normalize(text);
		if (value.isBlank()) {
			return Optional.empty();
		}
		Optional<LocalTime> clock = parseClock(value);
		if (clock.isPresent()) {
			return clock;
		}
		return parseSpokenTime(value);
	}

	public static Optional<Integer> parsePartySize(String text) {
		return SpanishNumberWords.parse(text)
			.filter(size -> size >= 1 && size <= 30);
	}

	public static boolean isName(String text) {
		return text != null && !text.isBlank() && !text.matches(".*\\d.*");
	}

	public static boolean isSpanishPhoneNumber(String text) {
		if (text == null) {
			return false;
		}
		String digits = text.replaceAll("[^+\\d]", "");
		if (isValidPhoneDigits(digits)) {
			return true;
		}
		return SpanishNumberWords.parseDigitSequence(text)
			.map(CaptureParsers::isValidPhoneDigits)
			.orElse(false);
	}

	public static Optional<SmsEligibility> parseSmsCapability(String text) {
		String value = SpanishNumberWords.normalize(text);
		if (value.isBlank()) {
			return Optional.empty();
		}
		if (value.matches("s[ií]|si|yes|vale|correcto|por supuesto|claro")) {
			return Optional.of(SmsEligibility.CAN_RECEIVE_SMS);
		}
		if ("no".equals(value)) {
			return Optional.of(SmsEligibility.CANNOT_RECEIVE_SMS);
		}

		if (value.matches("no lo s[eé]|no s[eé]")) {
			return Optional.of(SmsEligibility.UNKNOWN);
		}
		return Optional.empty();
	}

	private static Optional<LocalDate> parseDayMonthYear(String value, LocalDate today) {
		List<String> tokens = List.of(value.split("\\s+"));
		int monthIndex = -1;
		int month = -1;
		for (int i = 0; i < tokens.size(); i++) {
			Integer candidate = MONTHS.get(tokens.get(i));
			if (candidate != null) {
				monthIndex = i;
				month = candidate;
				break;
			}
		}
		if (monthIndex < 0) {
			return Optional.empty();
		}
		int day = parseDay(tokens, monthIndex).orElse(-1);
		if (day < 0) {
			return Optional.empty();
		}
		int year = resolveYear(tokens, monthIndex, today, month, day);
		try {
			return Optional.of(LocalDate.of(year, month, day));
		} catch (DateTimeException ignored) {
			return Optional.empty();
		}
	}

	private static Optional<Integer> parseDay(List<String> tokens, int monthIndex) {
		int dayEnd = monthIndex >= 1 && "de".equals(tokens.get(monthIndex - 1)) ? monthIndex - 1 : monthIndex;
		List<String> dayTokens = new ArrayList<>();
		for (int i = 0; i < dayEnd; i++) {
			String token = tokens.get(i);
			if (!"el".equals(token) && !"la".equals(token) && !"los".equals(token)) {
				dayTokens.add(token);
			}
		}
		if (dayTokens.isEmpty()) {
			return Optional.empty();
		}
		return SpanishNumberWords.parse(String.join(" ", dayTokens));
	}

	private static int resolveYear(List<String> tokens, int monthIndex, LocalDate today, int month, int day) {
		int index = monthIndex + 1;
		if (index < tokens.size() && ("de".equals(tokens.get(index)) || "del".equals(tokens.get(index)))) {
			index++;
			List<String> yearTokens = tokens.subList(index, tokens.size());
			String yearPhrase = String.join(" ", yearTokens);
			if (yearPhrase.contains("que viene")) {
				return today.getYear() + 1;
			}
			if (yearPhrase.contains("este ano") || yearPhrase.startsWith("este ")) {
				return today.getYear();
			}
			Optional<Integer> explicitYear = SpanishNumberWords.parse(yearPhrase);
			if (explicitYear.isPresent()) {
				return explicitYear.get();
			}
		}
		return nextOccurrenceYear(today, month, day);
	}

	private static int nextOccurrenceYear(LocalDate today, int month, int day) {
		try {
			LocalDate candidate = LocalDate.of(today.getYear(), month, day);
			return candidate.isBefore(today) ? today.getYear() + 1 : today.getYear();
		} catch (DateTimeException ignored) {
			return today.getYear() + 1;
		}
	}

	private static Optional<LocalTime> parseClock(String value) {
		String normalized = value.replaceFirst("^(a\\s+las|las)\\s+", "");
		Matcher matcher = CLOCK_PATTERN.matcher(normalized);
		if (!matcher.find()) {
			return Optional.empty();
		}
		int hour = Integer.parseInt(matcher.group(1));
		int minute = Integer.parseInt(matcher.group(2));
		if (hour > 23 || minute > 59) {
			return Optional.empty();
		}
		return Optional.of(LocalTime.of(hour, minute));
	}

	private static Optional<LocalTime> parseSpokenTime(String value) {
		boolean afternoon = value.contains("de la tarde") || value.contains("de la noche");
		boolean morning = value.contains("de la manana") || value.contains("de la madrugada");

		String stripped = value
			.replaceAll("de la (tarde|noche|manana|madrugada)", "")
			.replaceFirst("^(a\\s+las|las)\\s+", "")
			.strip();
		if (stripped.endsWith("en punto")) {
			stripped = stripped.substring(0, stripped.length() - "en punto".length()).strip();
		}
		if (stripped.isBlank()) {
			return Optional.empty();
		}

		String[] tokens = stripped.split("\\s+");
		Optional<Integer> hour = SpanishNumberWords.parse(tokens[0]);
		if (hour.isEmpty() || hour.get() < 1 || hour.get() > 24) {
			return Optional.empty();
		}

		int minute = 0;
		boolean minus = false;
		int index = 1;
		if (index < tokens.length) {
			if ("menos".equals(tokens[index])) {
				minus = true;
				index++;
			} else if ("y".equals(tokens[index])) {
				index++;
			}
		}
		if (index < tokens.length) {
			Optional<Integer> parsedMinute = minuteValue(tokens[index]);
			if (parsedMinute.isEmpty()) {
				return Optional.empty();
			}
			minute = parsedMinute.get();
		}

		int hour24 = applyPeriod(hour.get(), afternoon, morning);
		int totalMinutes = minus ? hour24 * 60 - minute : hour24 * 60 + minute;
		int normalizedHour = Math.floorMod(totalMinutes, 24 * 60) / 60;
		int normalizedMinute = Math.floorMod(totalMinutes, 60);
		return Optional.of(LocalTime.of(normalizedHour, normalizedMinute));
	}

	private static Optional<Integer> minuteValue(String token) {
		if ("media".equals(token)) {
			return Optional.of(30);
		}
		if ("cuarto".equals(token)) {
			return Optional.of(15);
		}
		return SpanishNumberWords.parse(token);
	}

	private static int applyPeriod(int hour, boolean afternoon, boolean morning) {
		if (morning) {
			return hour == 12 ? 0 : hour;
		}
		if (afternoon) {
			return hour < 12 ? hour + 12 : hour;
		}
		return hour;
	}

	private static boolean isValidPhoneDigits(String digits) {
		if (digits.startsWith("+34")) {
			return digits.length() == 12;
		}
		if (digits.startsWith("34")) {
			return digits.length() == 11;
		}
		return digits.length() == 9 && digits.matches("[6789]\\d{8}");
	}
}
