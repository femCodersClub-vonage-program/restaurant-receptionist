package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Locale;

import com.restaurantreceptionist.reservations.ConfirmedReservationCommand;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ConfirmationReadbackTests {

	private static final LocalDate FRIDAY = LocalDate.of(2027, 5, 14);

	private static final LocalTime LUNCH_TIME = LocalTime.of(14, 0);

	@Test
	void readsBackTheCompleteDateInSpanish() {
		String text = ConfirmationReadback.text(command("600123456", 2));

		assertThat(text).contains("viernes, 14 de mayo de 2027");
	}

	@Test
	void readsBackTheArrivalTime() {
		String text = ConfirmationReadback.text(command("600123456", 2));

		assertThat(text).contains("a las 14:00");
	}

	@ParameterizedTest
	@CsvSource({
		"1, 'para 1 persona.'",
		"4, 'para 4 personas.'"
	})
	void readsBackThePartySizeWithTheRightNumber(int partySize, String expected) {
		String text = ConfirmationReadback.text(command("600123456", partySize));

		assertThat(text).contains(expected);
	}

	@ParameterizedTest
	@ValueSource(strings = {"+34600123456", "600 123 456", "600-123-456"})
	void readsBackTheNationalNumberDigitByDigit(String phoneNumber) {
		String text = ConfirmationReadback.text(command(phoneNumber, 2));

		assertThat(text).contains("Teléfono de contacto: 6 0 0 1 2 3 4 5 6.");
	}

	@Test
	void doesNotImplyThatTheReservationIsAlreadyMade() {
		String text = ConfirmationReadback.text(command("600123456", 2)).toLowerCase(Locale.ROOT);

		assertThat(text).doesNotContain("confirmad", "queda reservad");
	}

	private static ConfirmedReservationCommand command(String phoneNumber, int partySize) {
		return new ConfirmedReservationCommand("Fictional", "Guest", phoneNumber, FRIDAY, LUNCH_TIME, partySize);
	}
}
