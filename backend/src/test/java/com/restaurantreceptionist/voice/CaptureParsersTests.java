package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;

import com.restaurantreceptionist.notifications.SmsEligibility;

import org.junit.jupiter.api.Test;

class CaptureParsersTests {

	private static final LocalDate TODAY = LocalDate.parse("2027-05-14");

	@Test
	void parsesRelativeAndAbsoluteDates() {
		assertThat(CaptureParsers.parseDate("hoy", TODAY)).contains(TODAY);
		assertThat(CaptureParsers.parseDate("mañana", TODAY)).contains(LocalDate.parse("2027-05-15"));
		assertThat(CaptureParsers.parseDate("2027-05-15", TODAY)).contains(LocalDate.parse("2027-05-15"));
		assertThat(CaptureParsers.parseDate("15/05/2027", TODAY)).contains(LocalDate.parse("2027-05-15"));
	}

	@Test
	void parsesSpokenDayAndMonthDates() {
		assertThat(CaptureParsers.parseDate("el once de noviembre", TODAY)).contains(LocalDate.parse("2027-11-11"));
		assertThat(CaptureParsers.parseDate("once de noviembre", TODAY)).contains(LocalDate.parse("2027-11-11"));
		assertThat(CaptureParsers.parseDate("el veinte de agosto del año que viene", TODAY))
			.contains(LocalDate.parse("2028-08-20"));
		assertThat(CaptureParsers.parseDate("uno de enero de dos mil treinta y tres", TODAY))
			.contains(LocalDate.parse("2033-01-01"));
		assertThat(CaptureParsers.parseDate("1 de enero de 2033", TODAY)).contains(LocalDate.parse("2033-01-01"));
	}

	@Test
	void respectsExplicitYearNotPrecededByDe() {
		assertThat(CaptureParsers.parseDate("14 de mayo 2028", TODAY)).contains(LocalDate.parse("2028-05-14"));
		assertThat(CaptureParsers.parseDate("14 de mayo del año dos mil veinticinco", TODAY)).contains(LocalDate.parse("2025-05-14"));
	}

	@Test
	void doesNotSilentlySubstituteUnparseableExplicitYear() {
		assertThat(CaptureParsers.parseDate("14 de mayo de chiripa", TODAY)).isEmpty();
	}

	@Test
	void rejectsUnparseableDates() {
		assertThat(CaptureParsers.parseDate("basura", TODAY)).isEmpty();
		assertThat(CaptureParsers.parseDate(null, TODAY)).isEmpty();
	}

	@Test
	void parsesTimesInCommonFormats() {
		assertThat(CaptureParsers.parseTime("21:00")).contains(LocalTime.parse("21:00"));
		assertThat(CaptureParsers.parseTime("las 13:30")).contains(LocalTime.parse("13:30"));
		assertThat(CaptureParsers.parseTime("9:05")).contains(LocalTime.parse("09:05"));
		assertThat(CaptureParsers.parseTime("a las 20 00")).contains(LocalTime.parse("20:00"));
	}

	@Test
	void parsesSpokenTimes() {
		assertThat(CaptureParsers.parseTime("ocho y media")).contains(LocalTime.parse("08:30"));
		assertThat(CaptureParsers.parseTime("nueve y cuarto")).contains(LocalTime.parse("09:15"));
		assertThat(CaptureParsers.parseTime("nueve y cuarto de la tarde")).contains(LocalTime.parse("21:15"));
		assertThat(CaptureParsers.parseTime("uno menos cuarto")).contains(LocalTime.parse("00:45"));
		assertThat(CaptureParsers.parseTime("ocho en punto")).contains(LocalTime.parse("08:00"));
		assertThat(CaptureParsers.parseTime("las dos de la tarde")).contains(LocalTime.parse("14:00"));
	}

	@Test
	void rejectsUnparseableOrOutOfRangeTimes() {
		assertThat(CaptureParsers.parseTime("veinticinco menos cinco")).isEmpty();
		assertThat(CaptureParsers.parseTime("25:00")).isEmpty();
		assertThat(CaptureParsers.parseTime(null)).isEmpty();
	}

	@Test
	void parsesPartySizeAsDigitsAndSpanishWords() {
		assertThat(CaptureParsers.parsePartySize("4")).contains(4);
		assertThat(CaptureParsers.parsePartySize("cuatro")).contains(4);
		assertThat(CaptureParsers.parsePartySize("treinta")).contains(30);
		assertThat(CaptureParsers.parsePartySize("veinticuatro")).contains(24);
	}

	@Test
	void parsesOutOfRangePartySizes() {
		assertThat(CaptureParsers.parsePartySize("0")).contains(0);
		assertThat(CaptureParsers.parsePartySize("31")).contains(31);
		assertThat(CaptureParsers.parsePartySize("treinta y uno")).contains(31);
	}

	@Test
	void rejectsUnparseablePartySizes() {
		assertThat(CaptureParsers.parsePartySize("basura")).isEmpty();
		assertThat(CaptureParsers.parsePartySize(null)).isEmpty();
	}

	@Test
	void acceptsNamesWithoutDigits() {
		assertThat(CaptureParsers.isName("Inés")).isTrue();
		assertThat(CaptureParsers.isName("García López")).isTrue();
		assertThat(CaptureParsers.isName("Inés 2")).isFalse();
		assertThat(CaptureParsers.isName("")).isFalse();
		assertThat(CaptureParsers.isName(null)).isFalse();
	}

	@Test
	void normalizesSpanishPhoneNumbersAsDigits() {
		assertThat(CaptureParsers.parseSpanishPhoneNumber("+34 612 345 678")).contains("+34612345678");
		assertThat(CaptureParsers.parseSpanishPhoneNumber("612 345 678")).contains("+34612345678");
		assertThat(CaptureParsers.parseSpanishPhoneNumber("912345678")).contains("+34912345678");
		assertThat(CaptureParsers.parseSpanishPhoneNumber("34 612 345 678")).isEmpty();
		assertThat(CaptureParsers.parseSpanishPhoneNumber("512345678")).isEmpty();
		assertThat(CaptureParsers.parseSpanishPhoneNumber("123")).isEmpty();
		assertThat(CaptureParsers.parseSpanishPhoneNumber(null)).isEmpty();
	}

	@Test
	void normalizesSpanishPhoneNumbersSpokenAsWords() {
		assertThat(CaptureParsers.parseSpanishPhoneNumber(
			"seiscientos treinta y cuatro tres tres nueve ochocientos tres")).contains("+34634339803");
		assertThat(CaptureParsers.parseSpanishPhoneNumber("seis uno dos tres cuatro cinco seis siete ocho")).contains("+34612345678");
	}

	@Test
	void mapsSmsCapabilityAnswers() {
		assertThat(CaptureParsers.parseSmsCapability("sí")).contains(SmsEligibility.CAN_RECEIVE_SMS);
		assertThat(CaptureParsers.parseSmsCapability("yes")).contains(SmsEligibility.CAN_RECEIVE_SMS);
		assertThat(CaptureParsers.parseSmsCapability("vale")).contains(SmsEligibility.CAN_RECEIVE_SMS);
		assertThat(CaptureParsers.parseSmsCapability("no")).contains(SmsEligibility.CANNOT_RECEIVE_SMS);
		assertThat(CaptureParsers.parseSmsCapability("no sé")).contains(SmsEligibility.UNKNOWN);
		assertThat(CaptureParsers.parseSmsCapability(null)).isEmpty();
	}
}
