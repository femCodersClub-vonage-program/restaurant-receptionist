package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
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
import com.restaurantreceptionist.config.ClockConfiguration;
import com.restaurantreceptionist.notifications.SmsEligibility;
import com.restaurantreceptionist.reservations.ConfirmedReservationCommand;
import com.restaurantreceptionist.reservations.DiningSession;
import com.restaurantreceptionist.reservations.ReservationCreationResult;
import com.restaurantreceptionist.reservations.ReservationCreationService;
import com.restaurantreceptionist.reservations.ReservationField;

@ExtendWith(MockitoExtension.class)
class ReservationConfirmationFlowTests {

	private static final UUID SESSION_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

	private static final LocalDate DATE = LocalDate.of(2027, 5, 20);
	private static final Clock CLOCK = clockAt(LocalDate.of(2027, 5, 19), LocalTime.of(12, 0));

	private static final CaptureResult.Prompt DATE_PROMPT = new CaptureResult.Prompt("¿Para qué día?");

	private static final ConfirmedReservationCommand COMMAND = new ConfirmedReservationCommand(
		"Lucía", "Martín Gómez", "+34600111222", DATE, LocalTime.of(21, 0), 4);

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
			voiceCallSessionService, guidedCaptureFlow, eventPublisher, CLOCK);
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
		assertThat(draft.getAlternativeDatesUsed()).isZero();
	}

	@Test
	void startAlternativeSkipsLunchWhenItsLastArrivalTimeHasPassedToday() {
		givenDraft();
		flow = flowAt(clockAt(DATE, LocalTime.of(18, 0)));
		when(guidedCaptureFlow.resumeCapture(session, CapturePurpose.ALTERNATIVE_DATE)).thenReturn(DATE_PROMPT);

		var result = flow.startAlternative(session);

		assertThat(result).isEqualTo(new CaptureResult.Prompt("Podemos buscar otra fecha. ¿Para qué día?"));
		assertThat(draft.getAlternativeDatesUsed()).isZero();
		verifyNoInteractions(availabilityService);
	}

	@Test
	void startAlternativeDoesNotOfferAServiceOnAnExpiredReservationDate() {
		givenDraft();
		flow = flowAt(clockAt(DATE.plusDays(1), LocalTime.of(10, 0)));
		when(guidedCaptureFlow.resumeCapture(session, CapturePurpose.ALTERNATIVE_DATE)).thenReturn(DATE_PROMPT);

		var result = flow.startAlternative(session);

		assertThat(result).isEqualTo(new CaptureResult.Prompt("Podemos buscar otra fecha. ¿Para qué día?"));
		verifyNoInteractions(availabilityService);
	}

	@Test
	void startAlternativeDoesNotOfferTheOtherServiceTwiceForTheSameDate() {
		givenDraft();
		draft.setSameDateOfferDate(DATE);
		when(guidedCaptureFlow.resumeCapture(session, CapturePurpose.ALTERNATIVE_DATE)).thenReturn(DATE_PROMPT);

		flow.startAlternative(session);

		verify(availabilityService, never()).findSameDateAlternative(any(), any(), anyInt());
		assertThat(draft.getAlternativeDatesUsed()).isZero();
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
	void acceptanceAfterTheOfferedServiceWindowClosesAsksForAnotherDate() {
		givenDraft();
		flow = flowAt(clockAt(DATE, LocalTime.of(15, 59)));
		givenOtherService(new SameDateAlternativeResult.Available(CapacitySummary.fromOccupied(DiningSession.LUNCH, 0)));
		flow.startAlternative(session);
		flow = flowAt(clockAt(DATE, LocalTime.of(16, 0)));
		when(guidedCaptureFlow.resumeCapture(session, CapturePurpose.ALTERNATIVE_DATE)).thenReturn(DATE_PROMPT);

		var result = flow.handleAlternative(session, new CallerInput.Speech("sí"));

		assertThat(result).isEqualTo(new CaptureResult.Prompt("Podemos buscar otra fecha. ¿Para qué día?"));
		verify(guidedCaptureFlow, never()).resumeCapture(session, CapturePurpose.ALTERNATIVE_TIME);
		assertThat(draft.getAlternativeDatesUsed()).isZero();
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

		assertThat(result).isEqualTo(new CaptureResult.Prompt(ConfirmationReadback.text(COMMAND)));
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

	@Test
	void confirmingCreatesTheReservationCompletesTheCallAndPublishesOneEvent() {
		givenDraft();
		var reservationId = UUID.randomUUID();
		when(reservationCreationService.create(COMMAND))
			.thenReturn(new ReservationCreationResult.Created(reservationId, DiningSession.DINNER));

		var result = flow.handleConfirmation(session, new CallerInput.Speech("Sí, son correctos."));

		assertThat(result).isEqualTo(new CaptureResult.Completed(ConfirmationFlowMessage.CONFIRMED.text()));
		verify(voiceCallSessionService).completeWithReservation(session, reservationId);
		verify(eventPublisher).publishEvent(new TelephoneReservationConfirmed(reservationId, SmsEligibility.CAN_RECEIVE_SMS));
	}

	@Test
	void confirmingWithoutAnSmsAnswerPublishesUnknownEligibility() {
		givenDraft();
		draft.setSmsCapability(null);
		var reservationId = UUID.randomUUID();
		when(reservationCreationService.create(COMMAND))
			.thenReturn(new ReservationCreationResult.Created(reservationId, DiningSession.DINNER));

		flow.handleConfirmation(session, new CallerInput.Speech("confirmo"));

		verify(eventPublisher).publishEvent(new TelephoneReservationConfirmed(reservationId, SmsEligibility.UNKNOWN));
	}

	@Test
	void capacityLostAtFinalValidationOffersAlternativesWithoutCompletingTheCall() {
		givenDraft();
		when(reservationCreationService.create(COMMAND)).thenReturn(
			new ReservationCreationResult.InsufficientCapacity(CapacitySummary.fromOccupied(DiningSession.DINNER, 28), 4));
		givenOtherService(new SameDateAlternativeResult.Available(CapacitySummary.fromOccupied(DiningSession.LUNCH, 0)));

		var result = flow.handleConfirmation(session, new CallerInput.Speech("sí"));

		assertThat(result).isEqualTo(new CaptureResult.Prompt(SameDateOfferQuestion.text(DiningSession.DINNER, 4)));
		verifyNoInteractions(voiceCallSessionService, eventPublisher);
	}

	@Test
	void askingForACorrectionAsksWhichField() {
		givenDraft();

		var result = flow.handleConfirmation(session, new CallerInput.Speech("quiero cambiar algo"));

		assertThat(result).isEqualTo(new CaptureResult.Prompt(ConfirmationFlowMessage.ASK_CORRECTION_FIELD.text()));
		assertThat(session.getCurrentStep()).isEqualTo(CurrentStep.CORRECTION_FIELD);
		verifyNoInteractions(reservationCreationService);
	}

	@Test
	void aThirdCorrectionRoundEndsWithoutReservation() {
		givenDraft();
		draft.setCorrectionRoundsUsed(ReservationConfirmationFlow.MAX_CORRECTION_ROUNDS);

		assertThat(flow.handleConfirmation(session, new CallerInput.Speech("no")))
			.isEqualTo(new CaptureResult.EndedWithoutReservation(ConfirmationFlowMessage.CORRECTIONS_EXHAUSTED.text()));
	}

	@Test
	void aRecognisedFieldHandsTheCorrectionToGuidedCaptureWithoutCountingTheRoundYet() {
		givenDraft();
		var datePrompt = new CaptureResult.Prompt("¿Para qué día?");
		when(guidedCaptureFlow.resumeCorrection(session, ReservationField.RESERVATION_DATE)).thenReturn(datePrompt);

		assertThat(flow.handleCorrectionField(session, new CallerInput.Speech("La fecha."))).isEqualTo(datePrompt);
		assertThat(draft.getCorrectionRoundsUsed()).isZero();
		assertThat(draft.getStepAttempts()).isZero();
	}

	@Test
	void refusingWhileChoosingAFieldEndsWithoutReservation() {
		givenDraft();

		assertThat(flow.handleCorrectionField(session, new CallerInput.Speech("ya no quiero")))
			.isEqualTo(new CaptureResult.EndedWithoutReservation(ConfirmationFlowMessage.REFUSED.text()));
		verifyNoInteractions(guidedCaptureFlow);
	}

	@Test
	void unrecognisedFieldsRetryWithAnOpenQuestionAndEndOnTheThirdAttempt() {
		givenDraft();
		var question = ConfirmationFlowMessage.ASK_CORRECTION_FIELD.text();

		assertThat(flow.handleCorrectionField(session, new CallerInput.Speech("el número"))).isEqualTo(
			new CaptureResult.Prompt(CallerInputRetryMessage.RETRY_STEP.text() + " " + question));
		flow.handleCorrectionField(session, new CallerInput.NoInput());

		assertThat(flow.handleCorrectionField(session, new CallerInput.Speech("nombre y apellidos")))
			.isEqualTo(new CaptureResult.EndedWithoutReservation(CallerInputRetryMessage.END_CALL.text()));
		verifyNoInteractions(guidedCaptureFlow);
	}

	@Test
	void providerErrorsWhileChoosingAFieldConsumeNoAttempt() {
		givenDraft();

		assertThat(flow.handleCorrectionField(session, new CallerInput.ProviderError())).isEqualTo(new CaptureResult.Prompt(
			VoiceFailureMessage.RETRY_STEP.text() + " " + ConfirmationFlowMessage.ASK_CORRECTION_FIELD.text()));
		assertThat(draft.getStepAttempts()).isZero();
	}

	@Test
	void refusingTheSummaryEndsWithoutCreatingAReservation() {
		givenDraft();

		assertThat(flow.handleConfirmation(session, new CallerInput.Speech("cancelar")))
			.isEqualTo(new CaptureResult.EndedWithoutReservation(ConfirmationFlowMessage.REFUSED.text()));
		verifyNoInteractions(reservationCreationService);
	}

	@Test
	void unclearAnswersToTheSummaryNeverCreateAndEndOnTheThirdAttempt() {
		givenDraft();

		assertThat(flow.handleConfirmation(session, new CallerInput.Speech("vale"))).isEqualTo(new CaptureResult.Prompt(
			CallerInputRetryMessage.RETRY_CONFIRMATION.text() + " " + ConfirmationReadback.text(COMMAND)));
		flow.handleConfirmation(session, new CallerInput.NoInput());

		assertThat(flow.handleConfirmation(session, new CallerInput.Speech("sí, pero la hora no")))
			.isEqualTo(new CaptureResult.EndedWithoutReservation(CallerInputRetryMessage.END_CALL.text()));
		verifyNoInteractions(reservationCreationService);
	}

	@Test
	void providerErrorsAtTheSummaryRepeatItOnceWithoutConsumingAnAttempt() {
		givenDraft();

		assertThat(flow.handleConfirmation(session, new CallerInput.ProviderError())).isEqualTo(new CaptureResult.Prompt(
			VoiceFailureMessage.RETRY_CONFIRMATION.text() + " " + ConfirmationReadback.text(COMMAND)));
		assertThat(draft.getStepAttempts()).isZero();

		assertThat(flow.handleConfirmation(session, new CallerInput.ProviderError()))
			.isEqualTo(new CaptureResult.EndedWithoutReservation(VoiceFailureMessage.END_CALL.text()));
		verifyNoInteractions(reservationCreationService);
	}

	@Test
	void anExpiredArrivalTimeIsCapturedAgainWithoutConsumingACorrectionRound() {
		givenDraft();
		draft.setCorrectionRoundsUsed(ReservationConfirmationFlow.MAX_CORRECTION_ROUNDS);
		when(reservationCreationService.create(COMMAND)).thenReturn(new ReservationCreationResult.InvalidData(
			ReservationField.ARRIVAL_TIME, ReservationCreationResult.InvalidData.Reason.TIME_NOT_IN_FUTURE));
		when(guidedCaptureFlow.resumeCorrection(session, ReservationField.ARRIVAL_TIME))
			.thenReturn(new CaptureResult.Prompt("¿A qué hora?"));

		var result = flow.handleConfirmation(session, new CallerInput.Speech("sí"));

		assertThat(result).isEqualTo(
			new CaptureResult.Prompt(CallerInputRetryMessage.RETRY_TODAY_PAST_HOUR.text() + " ¿A qué hora?"));

		// The guided capture applies the new time and hands back the summary.
		draft.setCapturePurpose(CapturePurpose.CORRECTION);
		flow.startConfirmation(session);

		assertThat(draft.getCorrectionRoundsUsed()).isEqualTo(ReservationConfirmationFlow.MAX_CORRECTION_ROUNDS);
		verifyNoInteractions(voiceCallSessionService, eventPublisher);
	}

	@Test
	void anUnexpectedValidationFailureEndsTheCallWithoutReservation() {
		givenDraft();
		when(reservationCreationService.create(COMMAND)).thenReturn(new ReservationCreationResult.InvalidData(
			ReservationField.PHONE_NUMBER, ReservationCreationResult.InvalidData.Reason.INVALID_FORMAT));

		var result = flow.handleConfirmation(session, new CallerInput.Speech("sí"));

		assertThat(result).isEqualTo(new CaptureResult.EndedWithoutReservation(VoiceFailureMessage.END_CALL.text()));
		verifyNoInteractions(voiceCallSessionService, eventPublisher, guidedCaptureFlow);
	}

	@Test
	void currentPromptRepeatsEachConfirmationQuestionWithoutCountingAnything() {
		givenDraft();
		draft.setStepAttempts(1);

		session.setCurrentStep(CurrentStep.FINAL_CONFIRMATION);
		assertThat(flow.currentPrompt(session)).isEqualTo(ConfirmationReadback.text(COMMAND));

		session.setCurrentStep(CurrentStep.OFFERING_SAME_DATE_SERVICE);
		assertThat(flow.currentPrompt(session)).isEqualTo(SameDateOfferQuestion.text(DiningSession.DINNER, 4));

		session.setCurrentStep(CurrentStep.CORRECTION_FIELD);
		assertThat(flow.currentPrompt(session)).isEqualTo(ConfirmationFlowMessage.ASK_CORRECTION_FIELD.text());

		assertThat(draft.getStepAttempts()).isEqualTo(1);
	}

	@ParameterizedTest
	@EnumSource(value = CurrentStep.class, names = { "FINAL_CONFIRMATION", "OFFERING_SAME_DATE_SERVICE", "CORRECTION_FIELD" },
		mode = EnumSource.Mode.EXCLUDE)
	void currentPromptRejectsGuidedCaptureSteps(CurrentStep step) {
		givenDraft();
		session.setCurrentStep(step);

		assertThatIllegalStateException().isThrownBy(() -> flow.currentPrompt(session));
	}

	private void givenDraft() {
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));
	}

	private void givenOtherService(SameDateAlternativeResult result) {
		when(availabilityService.findSameDateAlternative(DATE, DiningSession.DINNER, 4)).thenReturn(result);
	}

	private static VoiceReservationDraft completeDraft() {
		var draft = VoiceReservationDraft.create(SESSION_ID);
		draft.setReservationDate(DATE);
		draft.setArrivalTime(LocalTime.of(21, 0));
		draft.setPartySize((short) 4);
		draft.setFirstName("Lucía");
		draft.setLastName("Martín Gómez");
		draft.setPhoneNumber("+34600111222");
		draft.setSmsCapability(SmsEligibility.CAN_RECEIVE_SMS);
		return draft;
	}

	private ReservationConfirmationFlow flowAt(Clock clock) {
		return new ReservationConfirmationFlow(draftRepository, availabilityService, reservationCreationService,
			voiceCallSessionService, guidedCaptureFlow, eventPublisher, clock);
	}

	private static Clock clockAt(LocalDate date, LocalTime time) {
		return Clock.fixed(date.atTime(time).atZone(ClockConfiguration.RESTAURANT_ZONE).toInstant(),
			ClockConfiguration.RESTAURANT_ZONE);
	}
}
