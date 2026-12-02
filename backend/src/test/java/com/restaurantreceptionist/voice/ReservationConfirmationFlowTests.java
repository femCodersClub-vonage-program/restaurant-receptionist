package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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
import com.restaurantreceptionist.availability.CapacitySummary;
import com.restaurantreceptionist.availability.SameDateAlternativeResult;
import com.restaurantreceptionist.notifications.SmsEligibility;
import com.restaurantreceptionist.reservations.ConfirmedReservationCommand;
import com.restaurantreceptionist.reservations.DiningSession;
import com.restaurantreceptionist.reservations.ReservationCreationService;

@ExtendWith(MockitoExtension.class)
class ReservationConfirmationFlowTests {

	private static final UUID SESSION_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

	private static final LocalDate DATE = LocalDate.of(2027, 5, 20);

	private static final CaptureResult.Prompt DATE_PROMPT = new CaptureResult.Prompt("¿Para qué día?");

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
	void startAlternativeOffersTheOtherServiceOnceForTheDate() {
		givenDraft();
		givenOtherService(new SameDateAlternativeResult.Available(CapacitySummary.fromOccupied(DiningSession.LUNCH, 0)));

		var result = flow.startAlternative(session);

		assertThat(result).isEqualTo(new CaptureResult.Prompt(SameDateOfferQuestion.text(DiningSession.DINNER, 4)));
		assertThat(session.getCurrentStep()).isEqualTo(CurrentStep.OFFERING_SAME_DATE_SERVICE);
		assertThat(draft.getSameDateOfferDate()).isEqualTo(DATE);
		assertThat(draft.getAlternativeDatesUsed()).isZero();
	}

	@Test
	void startAlternativeAsksForAnotherDateWhenTheOtherServiceIsFull() {
		givenDraft();
		givenOtherService(new SameDateAlternativeResult.Unavailable(CapacitySummary.fromOccupied(DiningSession.LUNCH, 30), 4));
		when(guidedCaptureFlow.resumeCapture(session, CapturePurpose.ALTERNATIVE_DATE)).thenReturn(DATE_PROMPT);

		var result = flow.startAlternative(session);

		assertThat(result).isEqualTo(new CaptureResult.Prompt("Podemos buscar otra fecha. ¿Para qué día?"));
		assertThat(draft.getAlternativeDatesUsed()).isEqualTo(1);
	}

	@Test
	void startAlternativeDoesNotOfferTheOtherServiceTwiceForTheSameDate() {
		givenDraft();
		draft.setSameDateOfferDate(DATE);
		when(guidedCaptureFlow.resumeCapture(session, CapturePurpose.ALTERNATIVE_DATE)).thenReturn(DATE_PROMPT);

		flow.startAlternative(session);

		verify(availabilityService, never()).findSameDateAlternative(any(), any(), anyInt());
		assertThat(draft.getAlternativeDatesUsed()).isEqualTo(1);
	}

	@Test
	void startAlternativeEndsTheCallWhenNoAlternativeDateIsLeft() {
		givenDraft();
		draft.setSameDateOfferDate(DATE);
		draft.setAlternativeDatesUsed(AlternativeAction.MAX_ALTERNATIVE_DATES);

		var result = flow.startAlternative(session);

		assertThat(result).isEqualTo(
			new CaptureResult.EndedWithoutReservation(ConfirmationFlowMessage.NO_ALTERNATIVE_LEFT.text()));
	}

	@Test
	void startAlternativeAfterACorrectionCountsTheRound() {
		givenDraft();
		draft.setCapturePurpose(CapturePurpose.CORRECTION);
		draft.setSameDateOfferDate(DATE);
		draft.setAlternativeDatesUsed(AlternativeAction.MAX_ALTERNATIVE_DATES);

		flow.startAlternative(session);

		assertThat(draft.getCorrectionRoundsUsed()).isEqualTo(1);
	}

	@Test
	void acceptingTheOfferCapturesATimeInTheOtherService() {
		givenDraft();
		var timePrompt = new CaptureResult.Prompt("¿A qué hora?");
		when(guidedCaptureFlow.resumeCapture(session, CapturePurpose.ALTERNATIVE_TIME)).thenReturn(timePrompt);

		assertThat(flow.handleAlternative(session, new CallerInput.Speech("Sí, de acuerdo"))).isEqualTo(timePrompt);
	}

	@Test
	void decliningTheOfferAsksForAnotherDate() {
		givenDraft();
		draft.setSameDateOfferDate(DATE);
		when(guidedCaptureFlow.resumeCapture(session, CapturePurpose.ALTERNATIVE_DATE)).thenReturn(DATE_PROMPT);

		var result = flow.handleAlternative(session, new CallerInput.Speech("no, gracias"));

		assertThat(result).isEqualTo(new CaptureResult.Prompt("Podemos buscar otra fecha. ¿Para qué día?"));
		verify(availabilityService, never()).findSameDateAlternative(any(), any(), anyInt());
	}

	@Test
	void refusingDuringTheOfferEndsWithoutReservation() {
		givenDraft();

		assertThat(flow.handleAlternative(session, new CallerInput.Speech("no quiero reservar")))
			.isEqualTo(new CaptureResult.EndedWithoutReservation(ConfirmationFlowMessage.REFUSED.text()));
	}

	@Test
	void unclearAnswersToTheOfferRetryAndEndOnTheThirdAttempt() {
		givenDraft();
		var offer = SameDateOfferQuestion.text(DiningSession.DINNER, 4);

		assertThat(flow.handleAlternative(session, new CallerInput.Speech("vale"))).isEqualTo(
			new CaptureResult.Prompt(CallerInputRetryMessage.RETRY_CONFIRMATION.text() + " " + offer));
		flow.handleAlternative(session, new CallerInput.NoInput());

		assertThat(flow.handleAlternative(session, new CallerInput.Speech("no sé")))
			.isEqualTo(new CaptureResult.EndedWithoutReservation(CallerInputRetryMessage.END_CALL.text()));
	}

	@Test
	void providerErrorsDuringTheOfferConsumeNoAttemptAndEndOnTheSecond() {
		givenDraft();
		var offer = SameDateOfferQuestion.text(DiningSession.DINNER, 4);

		assertThat(flow.handleAlternative(session, new CallerInput.ProviderError())).isEqualTo(
			new CaptureResult.Prompt(VoiceFailureMessage.RETRY_STEP.text() + " " + offer));
		assertThat(draft.getStepAttempts()).isZero();

		assertThat(flow.handleAlternative(session, new CallerInput.ProviderError()))
			.isEqualTo(new CaptureResult.EndedWithoutReservation(VoiceFailureMessage.END_CALL.text()));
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

	private void givenOtherService(SameDateAlternativeResult result) {
		when(availabilityService.findSameDateAlternative(DATE, DiningSession.DINNER, 4)).thenReturn(result);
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
