package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import com.restaurantreceptionist.availability.AvailabilityService;
import com.restaurantreceptionist.notifications.SmsEligibility;
import com.restaurantreceptionist.reservations.ConfirmedReservationCommand;
import com.restaurantreceptionist.reservations.ReservationCreationService;

@ExtendWith(MockitoExtension.class)
class ReservationConfirmationFlowTests {

	private static final UUID SESSION_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

	@Mock
	private VoiceReservationDraftRepository draftRepository;

	@Mock
	private AvailabilityService availabilityService;

	@Mock
	private ReservationCreationService reservationCreationService;

	@Mock
	private VoiceCallSessionService voiceCallSessionService;

	@Mock
	private GuidedCaptureFlow guidedCaptureFlow;

	@Mock
	private ApplicationEventPublisher eventPublisher;

	private ReservationConfirmationFlow flow;

	private VoiceCallSession session;

	private VoiceReservationDraft draft;

	@BeforeEach
	void setUp() {
		flow = new ReservationConfirmationFlow(draftRepository, availabilityService, reservationCreationService,
			voiceCallSessionService, guidedCaptureFlow, eventPublisher);
		session = VoiceCallSession.create("call-uuid", null);
		draft = completeDraft();
	}

	@Test
	void startConfirmationReadsBackTheDraftAndAwaitsFinalConfirmation() {
		givenDraft();
		draft.setStepAttempts(2);
		draft.setConsecutiveTechnicalFailures(1);

		var result = flow.startConfirmation(session);

		assertThat(result).isEqualTo(new CaptureResult.Prompt(ConfirmationReadback.text(new ConfirmedReservationCommand(
			"Lucía", "Martín Gómez", "+34600111222", LocalDate.of(2027, 5, 20), LocalTime.of(21, 0), 4))));
		assertThat(session.getCurrentStep()).isEqualTo(CurrentStep.FINAL_CONFIRMATION);
		assertThat(draft.getStepAttempts()).isZero();
		assertThat(draft.getConsecutiveTechnicalFailures()).isZero();
	}

	@Test
	void startConfirmationAfterAValidCorrectionCountsOneRoundOnlyOnce() {
		givenDraft();
		draft.setCapturePurpose(CapturePurpose.CORRECTION);

		flow.startConfirmation(session);
		flow.startConfirmation(session);

		assertThat(draft.getCorrectionRoundsUsed()).isEqualTo(1);
		assertThat(draft.getCapturePurpose()).isNull();
	}

	@Test
	void startConfirmationAfterInitialCaptureCountsNoRound() {
		givenDraft();
		draft.setCapturePurpose(CapturePurpose.INITIAL);

		flow.startConfirmation(session);

		assertThat(draft.getCorrectionRoundsUsed()).isZero();
	}

	private void givenDraft() {
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));
	}

	private static VoiceReservationDraft completeDraft() {
		var draft = VoiceReservationDraft.create(SESSION_ID);
		draft.setReservationDate(LocalDate.of(2027, 5, 20));
		draft.setArrivalTime(LocalTime.of(21, 0));
		draft.setPartySize((short) 4);
		draft.setFirstName("Lucía");
		draft.setLastName("Martín Gómez");
		draft.setPhoneNumber("+34600111222");
		draft.setSmsCapability(SmsEligibility.CAN_RECEIVE_SMS);
		return draft;
	}
}
