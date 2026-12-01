package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;

import com.restaurantreceptionist.reservations.ReservationField;

import org.junit.jupiter.api.Test;

class CaptureStepMappingTests {

	@Test
	void capturePurposeMapsToCaptureStep() {
		assertThat(CurrentStep.fromCapturePurpose(CapturePurpose.INITIAL)).contains(CurrentStep.RESERVATION_DATE);
		assertThat(CurrentStep.fromCapturePurpose(CapturePurpose.ALTERNATIVE_DATE)).contains(CurrentStep.RESERVATION_DATE);
		assertThat(CurrentStep.fromCapturePurpose(CapturePurpose.ALTERNATIVE_TIME)).contains(CurrentStep.ARRIVAL_TIME);
		assertThat(CurrentStep.fromCapturePurpose(CapturePurpose.CORRECTION)).isEmpty();
	}

	@Test
	void reservationFieldMapsToCaptureStep() {
		assertThat(CurrentStep.fromReservationField(ReservationField.RESERVATION_DATE)).isEqualTo(CurrentStep.RESERVATION_DATE);
		assertThat(CurrentStep.fromReservationField(ReservationField.ARRIVAL_TIME)).isEqualTo(CurrentStep.ARRIVAL_TIME);
		assertThat(CurrentStep.fromReservationField(ReservationField.PARTY_SIZE)).isEqualTo(CurrentStep.PARTY_SIZE);
		assertThat(CurrentStep.fromReservationField(ReservationField.FIRST_NAME)).isEqualTo(CurrentStep.FIRST_NAME);
		assertThat(CurrentStep.fromReservationField(ReservationField.LAST_NAME)).isEqualTo(CurrentStep.LAST_NAME);
		assertThat(CurrentStep.fromReservationField(ReservationField.PHONE_NUMBER)).isEqualTo(CurrentStep.PHONE_NUMBER);
	}
}
