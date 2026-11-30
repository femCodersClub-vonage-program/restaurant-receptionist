package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import com.restaurantreceptionist.notifications.SmsEligibility;

import org.junit.jupiter.api.Test;

class VoiceReservationDraftTests {

	private static final UUID SESSION_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

	@Test
	void createSetsSessionIdAndZeroedCounters() {
		var draft = VoiceReservationDraft.create(SESSION_ID);

		assertThat(draft.getSessionId()).isEqualTo(SESSION_ID);
		assertThat(draft.getFirstName()).isNull();
		assertThat(draft.getLastName()).isNull();
		assertThat(draft.getPhoneNumber()).isNull();
		assertThat(draft.getSmsCapability()).isNull();
		assertThat(draft.getReservationDate()).isNull();
		assertThat(draft.getArrivalTime()).isNull();
		assertThat(draft.getPartySize()).isNull();
		assertThat(draft.getSameDateOfferDate()).isNull();
		assertThat(draft.getCapturePurpose()).isNull();
		assertThat(draft.getCorrectionRoundsUsed()).isZero();
		assertThat(draft.getAlternativeDatesUsed()).isZero();
		assertThat(draft.getStepAttempts()).isZero();
		assertThat(draft.getConsecutiveTechnicalFailures()).isZero();
	}

	@Test
	void createRejectsNullSessionId() {
		assertThatNullPointerException().isThrownBy(() -> VoiceReservationDraft.create(null));
	}

	@Test
	void settersStoreCaptureFields() {
		var draft = VoiceReservationDraft.create(SESSION_ID);

		draft.setFirstName("Inés");
		draft.setLastName("García");
		draft.setPhoneNumber("+34 600 000 000");
		draft.setSmsCapability(SmsEligibility.CAN_RECEIVE_SMS);
		draft.setReservationDate(LocalDate.parse("2027-05-14"));
		draft.setArrivalTime(LocalTime.parse("13:30"));
		draft.setPartySize((short) 4);
		draft.setSameDateOfferDate(LocalDate.parse("2027-05-14"));
		draft.setCapturePurpose(CapturePurpose.CORRECTION);
		draft.setCorrectionRoundsUsed(1);
		draft.setAlternativeDatesUsed(2);
		draft.setStepAttempts(3);
		draft.setConsecutiveTechnicalFailures(4);

		assertThat(draft.getFirstName()).isEqualTo("Inés");
		assertThat(draft.getLastName()).isEqualTo("García");
		assertThat(draft.getPhoneNumber()).isEqualTo("+34 600 000 000");
		assertThat(draft.getSmsCapability()).isEqualTo(SmsEligibility.CAN_RECEIVE_SMS);
		assertThat(draft.getReservationDate()).isEqualTo(LocalDate.parse("2027-05-14"));
		assertThat(draft.getArrivalTime()).isEqualTo(LocalTime.parse("13:30"));
		assertThat(draft.getPartySize()).isEqualTo((short) 4);
		assertThat(draft.getSameDateOfferDate()).isEqualTo(LocalDate.parse("2027-05-14"));
		assertThat(draft.getCapturePurpose()).isEqualTo(CapturePurpose.CORRECTION);
		assertThat(draft.getCorrectionRoundsUsed()).isEqualTo(1);
		assertThat(draft.getAlternativeDatesUsed()).isEqualTo(2);
		assertThat(draft.getStepAttempts()).isEqualTo(3);
		assertThat(draft.getConsecutiveTechnicalFailures()).isEqualTo(4);
	}
}
