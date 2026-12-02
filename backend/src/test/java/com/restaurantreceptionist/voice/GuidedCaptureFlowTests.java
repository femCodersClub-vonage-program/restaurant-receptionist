package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;
import java.util.UUID;

import com.restaurantreceptionist.availability.AvailabilityService;
import com.restaurantreceptionist.availability.CapacitySummary;
import com.restaurantreceptionist.availability.PartyFitResult;
import com.restaurantreceptionist.config.ClockConfiguration;
import com.restaurantreceptionist.notifications.SmsEligibility;
import com.restaurantreceptionist.reservations.DiningSession;
import com.restaurantreceptionist.reservations.ReservationField;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class GuidedCaptureFlowTests {

	private static final Instant NOW = Instant.parse("2027-05-14T13:30:00Z");

	private static final Clock CLOCK = Clock.fixed(NOW, ClockConfiguration.RESTAURANT_ZONE);

	private static final UUID SESSION_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

	@Mock
	private VoiceReservationDraftRepository draftRepository;

	@Mock
	private AvailabilityService availabilityService;

	private GuidedCaptureFlow flow;

	@BeforeEach
	void setUp() {
		flow = new GuidedCaptureFlow(draftRepository, availabilityService, CLOCK);
	}

	@Test
	void resumeCaptureInitialPromptsDateAndResetsCounters() {
		var session = newSession();
		var draft = VoiceReservationDraft.create(SESSION_ID);
		draft.setStepAttempts(2);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		var result = flow.resumeCapture(session, CapturePurpose.INITIAL);

		assertThat(result).isInstanceOf(CaptureResult.Prompt.class);
		assertThat(session.getCurrentStep()).isEqualTo(CurrentStep.RESERVATION_DATE);
		assertThat(draft.getCapturePurpose()).isEqualTo(CapturePurpose.INITIAL);
		assertThat(draft.getStepAttempts()).isZero();
	}

	@Test
	void resumeCaptureAlternativeTimePositionsArrivalTime() {
		var session = newSession();
		var draft = VoiceReservationDraft.create(SESSION_ID);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		flow.resumeCapture(session, CapturePurpose.ALTERNATIVE_TIME);

		assertThat(session.getCurrentStep()).isEqualTo(CurrentStep.ARRIVAL_TIME);
	}

	@Test
	void resumeCaptureCorrectionHasNoStartingStep() {
		var session = newSession();

		assertThatThrownBy(() -> flow.resumeCapture(session, CapturePurpose.CORRECTION))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void resumeCorrectionPositionsAtTargetField() {
		var session = newSession();
		var draft = VoiceReservationDraft.create(SESSION_ID);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		var result = flow.resumeCorrection(session, ReservationField.ARRIVAL_TIME);

		assertThat(result).isInstanceOf(CaptureResult.Prompt.class);
		assertThat(session.getCurrentStep()).isEqualTo(CurrentStep.ARRIVAL_TIME);
		assertThat(draft.getCapturePurpose()).isEqualTo(CapturePurpose.CORRECTION);
		assertThat(draft.getStepAttempts()).isZero();
	}

	@Test
	void resumeCorrectionWithoutDraftThrows() {
		var session = newSession();
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.empty());

		assertThatThrownBy(() -> flow.resumeCorrection(session, ReservationField.ARRIVAL_TIME))
			.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void resumeCaptureInitialCreatesDraftWhenAbsent() {
		var session = newSession();
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.empty());
		when(draftRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

		var result = flow.resumeCapture(session, CapturePurpose.INITIAL);

		assertThat(result).isInstanceOf(CaptureResult.Prompt.class);
		assertThat(session.getCurrentStep()).isEqualTo(CurrentStep.RESERVATION_DATE);
		verify(draftRepository).save(any(VoiceReservationDraft.class));
	}

	@Test
	void resumeCaptureAlternativeTimeWithoutDraftThrows() {
		var session = newSession();
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.empty());

		assertThatThrownBy(() -> flow.resumeCapture(session, CapturePurpose.ALTERNATIVE_TIME))
			.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void captureFieldWithoutDraftThrows() {
		var session = atStep(CurrentStep.RESERVATION_DATE);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.empty());

		assertThatThrownBy(() -> flow.captureField(session, new CallerInput.Speech("mañana")))
			.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void providerErrorRepeatsStepOnFirstFailure() {
		var session = atStep(CurrentStep.RESERVATION_DATE);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		var result = flow.captureField(session, new CallerInput.ProviderError());

		assertThat(result).isEqualTo(new CaptureResult.Prompt(
			VoiceFailureMessage.RETRY_STEP.text() + " " + CurrentStep.RESERVATION_DATE.getPrompt()));
		assertThat(draft.getConsecutiveTechnicalFailures()).isEqualTo(1);
		assertThat(draft.getStepAttempts()).isZero();
	}

	@Test
	void providerErrorEndsCallOnSecondConsecutiveFailure() {
		var session = atStep(CurrentStep.RESERVATION_DATE);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		draft.setConsecutiveTechnicalFailures(1);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		var result = flow.captureField(session, new CallerInput.ProviderError());

		assertThat(result).isEqualTo(new CaptureResult.EndedWithoutReservation(VoiceFailureMessage.END_CALL.text()));
		assertThat(draft.getConsecutiveTechnicalFailures()).isEqualTo(2);
	}

	@Test
	void noInputConsumesAnAttempt() {
		var session = atStep(CurrentStep.RESERVATION_DATE);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		var result = flow.captureField(session, new CallerInput.NoInput());

		assertThat(result).isInstanceOf(CaptureResult.Prompt.class);
		assertThat(draft.getStepAttempts()).isEqualTo(1);
	}

	@Test
	void thirdFailedAttemptEndsTheCall() {
		var session = atStep(CurrentStep.RESERVATION_DATE);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		draft.setStepAttempts(2);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		var result = flow.captureField(session, new CallerInput.NoInput());

		assertThat(result).isEqualTo(new CaptureResult.EndedWithoutReservation(CallerInputRetryMessage.END_CALL.text()));
		assertThat(draft.getStepAttempts()).isEqualTo(3);
	}

	@Test
	void invalidDateConsumesAnAttempt() {
		var session = atStep(CurrentStep.RESERVATION_DATE);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		var result = flow.captureField(session, new CallerInput.Speech("2020-01-01"));

		assertThat(result).isInstanceOf(CaptureResult.Prompt.class);
		assertThat(draft.getStepAttempts()).isEqualTo(1);
		assertThat(draft.getReservationDate()).isNull();
	}

	@Test
	void validDateAdvancesToArrivalTime() {
		var session = atStep(CurrentStep.RESERVATION_DATE);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		var result = flow.captureField(session, new CallerInput.Speech("mañana"));

		assertThat(result).isInstanceOf(CaptureResult.Prompt.class);
		assertThat(draft.getReservationDate()).isEqualTo(LocalDate.parse("2027-05-15"));
		assertThat(session.getCurrentStep()).isEqualTo(CurrentStep.ARRIVAL_TIME);
		assertThat(draft.getStepAttempts()).isZero();
	}

	@Test
	void validTimeAdvancesToPartySize() {
		var session = atStep(CurrentStep.ARRIVAL_TIME);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		draft.setReservationDate(LocalDate.parse("2027-05-15"));
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		var result = flow.captureField(session, new CallerInput.Speech("21:00"));

		assertThat(result).isInstanceOf(CaptureResult.Prompt.class);
		assertThat(draft.getArrivalTime()).isEqualTo(LocalTime.parse("21:00"));
		assertThat(session.getCurrentStep()).isEqualTo(CurrentStep.PARTY_SIZE);
	}

	@Test
	void sameDayTimeAlreadyPassedIsInvalid() {
		var session = atStep(CurrentStep.ARRIVAL_TIME);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		draft.setReservationDate(LocalDate.parse("2027-05-14"));
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		var result = flow.captureField(session, new CallerInput.Speech("13:00"));

		assertThat(result).isInstanceOf(CaptureResult.Prompt.class);
		assertThat(draft.getArrivalTime()).isNull();
		assertThat(draft.getStepAttempts()).isEqualTo(1);
	}

	@Test
	void outOfWindowTimeExplainsValidWindowsAndConsumesAnAttempt() {
		var session = atStep(CurrentStep.ARRIVAL_TIME);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		draft.setReservationDate(LocalDate.parse("2027-05-15"));
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		var result = flow.captureField(session, new CallerInput.Speech("17:00"));

		assertThat(result).isInstanceOf(CaptureResult.Prompt.class);
		assertThat(((CaptureResult.Prompt) result).text()).startsWith(CallerInputRetryMessage.INVALID_ARRIVAL_TIME.text());
		assertThat(draft.getArrivalTime()).isNull();
		assertThat(draft.getStepAttempts()).isEqualTo(1);
	}

	@Test
	void partySizeThatFitsAdvancesToFirstName() {
		var session = atStep(CurrentStep.PARTY_SIZE);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		draft.setReservationDate(LocalDate.parse("2027-05-15"));
		draft.setArrivalTime(LocalTime.parse("21:00"));
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));
		when(availabilityService.checkPartyFit(any(), any(), anyInt()))
			.thenReturn(new PartyFitResult.Fits(CapacitySummary.fromOccupied(DiningSession.DINNER, 0)));

		var result = flow.captureField(session, new CallerInput.Speech("cuatro"));

		assertThat(result).isInstanceOf(CaptureResult.Prompt.class);
		assertThat(draft.getPartySize()).isEqualTo((short) 4);
		assertThat(session.getCurrentStep()).isEqualTo(CurrentStep.FIRST_NAME);
	}

	@Test
	void partySizeWithInsufficientCapacityHandsOff() {
		var session = atStep(CurrentStep.PARTY_SIZE);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		draft.setReservationDate(LocalDate.parse("2027-05-15"));
		draft.setArrivalTime(LocalTime.parse("21:00"));
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));
		when(availabilityService.checkPartyFit(any(), any(), anyInt()))
			.thenReturn(new PartyFitResult.InsufficientCapacity(CapacitySummary.fromOccupied(DiningSession.DINNER, 30), 10));

		var result = flow.captureField(session, new CallerInput.Speech("10"));

		assertThat(result).isEqualTo(new CaptureResult.CapacityShortage());
		assertThat(draft.getPartySize()).isEqualTo((short) 10);
	}

	@Test
	void outOfRangePartySizeExplainsLimitAndConsumesAnAttempt() {
		var session = atStep(CurrentStep.PARTY_SIZE);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		draft.setReservationDate(LocalDate.parse("2027-05-15"));
		draft.setArrivalTime(LocalTime.parse("21:00"));
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		var result = flow.captureField(session, new CallerInput.Speech("31"));

		assertThat(result).isInstanceOf(CaptureResult.Prompt.class);
		assertThat(((CaptureResult.Prompt) result).text()).startsWith(CallerInputRetryMessage.INVALID_PARTY_SIZE.text());
		assertThat(draft.getStepAttempts()).isEqualTo(1);
		assertThat(draft.getPartySize()).isNull();
	}

	@Test
	void capturesAllFieldsAndReturnsSummaryReady() {
		var session = newSession();
		var draft = VoiceReservationDraft.create(SESSION_ID);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));
		when(availabilityService.checkPartyFit(any(), any(), anyInt()))
			.thenReturn(new PartyFitResult.Fits(CapacitySummary.fromOccupied(DiningSession.DINNER, 0)));

		flow.resumeCapture(session, CapturePurpose.INITIAL);
		flow.captureField(session, new CallerInput.Speech("2027-05-15"));
		flow.captureField(session, new CallerInput.Speech("21:00"));
		flow.captureField(session, new CallerInput.Speech("4"));
		flow.captureField(session, new CallerInput.Speech("Inés"));
		flow.captureField(session, new CallerInput.Speech("García"));
		flow.captureField(session, new CallerInput.Speech("612 345 678"));

		var result = flow.captureField(session, new CallerInput.Speech("sí"));

		assertThat(result).isEqualTo(new CaptureResult.SummaryReady());
		assertThat(draft.getSmsCapability()).isEqualTo(SmsEligibility.CAN_RECEIVE_SMS);
		assertThat(draft.getReservationDate()).isEqualTo(LocalDate.parse("2027-05-15"));
		assertThat(draft.getArrivalTime()).isEqualTo(LocalTime.parse("21:00"));
		assertThat(draft.getPartySize()).isEqualTo((short) 4);
		assertThat(draft.getFirstName()).isEqualTo("Inés");
		assertThat(draft.getLastName()).isEqualTo("García");
		assertThat(draft.getPhoneNumber()).isEqualTo("+34612345678");
	}

	@Test
	void unknownSmsCapabilityStillCompletesCapture() {
		var session = atStep(CurrentStep.SMS_CAPABILITY);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		var result = flow.captureField(session, new CallerInput.Speech("no sé"));

		assertThat(result).isEqualTo(new CaptureResult.SummaryReady());
		assertThat(draft.getSmsCapability()).isEqualTo(SmsEligibility.UNKNOWN);
	}

	@Test
	void unintelligibleSmsCapabilityConsumesAnAttempt() {
		var session = atStep(CurrentStep.SMS_CAPABILITY);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		var result = flow.captureField(session, new CallerInput.Speech("tal vez"));

		assertThat(result).isInstanceOf(CaptureResult.Prompt.class);
		assertThat(draft.getStepAttempts()).isEqualTo(1);
		assertThat(draft.getSmsCapability()).isNull();
	}

	@Test
	void weekdayPhraseIsInvalidAndConsumesAnAttempt() {
		var session = atStep(CurrentStep.RESERVATION_DATE);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		var result = flow.captureField(session, new CallerInput.Speech("este lunes"));

		assertThat(result).isInstanceOf(CaptureResult.Prompt.class);
		assertThat(draft.getStepAttempts()).isEqualTo(1);
		assertThat(draft.getReservationDate()).isNull();
	}

	@Test
	void rejectsInputOnNonCaptureStep() {
		var session = newSession();
		var draft = VoiceReservationDraft.create(SESSION_ID);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		assertThatThrownBy(() -> flow.captureField(session, new CallerInput.Speech("hola")))
			.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void correctionReturnsToSummaryAfterValidDate() {
		var session = atStep(CurrentStep.RESERVATION_DATE);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		draft.setCapturePurpose(CapturePurpose.CORRECTION);
		draft.setReservationDate(LocalDate.parse("2027-05-20"));
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		var result = flow.captureField(session, new CallerInput.Speech("2027-05-22"));

		assertThat(result).isEqualTo(new CaptureResult.SummaryReady());
		assertThat(draft.getReservationDate()).isEqualTo(LocalDate.parse("2027-05-22"));
		assertThat(session.getCurrentStep()).isEqualTo(CurrentStep.RESERVATION_DATE);
	}

	@Test
	void correctionReturnsToSummaryAfterValidTime() {
		var session = atStep(CurrentStep.ARRIVAL_TIME);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		draft.setCapturePurpose(CapturePurpose.CORRECTION);
		draft.setReservationDate(LocalDate.parse("2027-05-15"));
		draft.setArrivalTime(LocalTime.parse("20:00"));
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		var result = flow.captureField(session, new CallerInput.Speech("21:00"));

		assertThat(result).isEqualTo(new CaptureResult.SummaryReady());
		assertThat(draft.getArrivalTime()).isEqualTo(LocalTime.parse("21:00"));
		assertThat(session.getCurrentStep()).isEqualTo(CurrentStep.ARRIVAL_TIME);
	}

	@Test
	void correctionReturnsToSummaryAfterValidPartySize() {
		var session = atStep(CurrentStep.PARTY_SIZE);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		draft.setCapturePurpose(CapturePurpose.CORRECTION);
		draft.setReservationDate(LocalDate.parse("2027-05-15"));
		draft.setArrivalTime(LocalTime.parse("21:00"));
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));
		when(availabilityService.checkPartyFit(any(), any(), anyInt()))
			.thenReturn(new PartyFitResult.Fits(CapacitySummary.fromOccupied(DiningSession.DINNER, 0)));

		var result = flow.captureField(session, new CallerInput.Speech("seis"));

		assertThat(result).isEqualTo(new CaptureResult.SummaryReady());
		assertThat(draft.getPartySize()).isEqualTo((short) 6);
		assertThat(session.getCurrentStep()).isEqualTo(CurrentStep.PARTY_SIZE);
	}

	@Test
	void correctionReturnsToSummaryAfterValidName() {
		var session = atStep(CurrentStep.FIRST_NAME);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		draft.setCapturePurpose(CapturePurpose.CORRECTION);
		draft.setFirstName("Inés");
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		var result = flow.captureField(session, new CallerInput.Speech("María"));

		assertThat(result).isEqualTo(new CaptureResult.SummaryReady());
		assertThat(draft.getFirstName()).isEqualTo("María");
		assertThat(session.getCurrentStep()).isEqualTo(CurrentStep.FIRST_NAME);
	}

	@Test
	void correctingPhoneRequiresNewSmsAnswerBeforeSummary() {
		var session = atStep(CurrentStep.PHONE_NUMBER);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		draft.setCapturePurpose(CapturePurpose.CORRECTION);
		draft.setPhoneNumber("+34612345678");
		draft.setSmsCapability(SmsEligibility.CAN_RECEIVE_SMS);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		var phoneResult = flow.captureField(session, new CallerInput.Speech("612 999 888"));

		assertThat(phoneResult).isInstanceOf(CaptureResult.Prompt.class);
		assertThat(session.getCurrentStep()).isEqualTo(CurrentStep.SMS_CAPABILITY);
		assertThat(draft.getPhoneNumber()).isEqualTo("+34612999888");

		var smsResult = flow.captureField(session, new CallerInput.Speech("no"));

		assertThat(smsResult).isEqualTo(new CaptureResult.SummaryReady());
		assertThat(draft.getSmsCapability()).isEqualTo(SmsEligibility.CANNOT_RECEIVE_SMS);
	}

	@Test
	void correctingDateRechecksCapacityAndHandsOffOnShortage() {
		var session = atStep(CurrentStep.RESERVATION_DATE);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		draft.setCapturePurpose(CapturePurpose.CORRECTION);
		draft.setReservationDate(LocalDate.parse("2027-05-15"));
		draft.setArrivalTime(LocalTime.parse("21:00"));
		draft.setPartySize((short) 10);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));
		when(availabilityService.checkPartyFit(any(), any(), anyInt()))
			.thenReturn(new PartyFitResult.InsufficientCapacity(
				CapacitySummary.fromOccupied(DiningSession.DINNER, 25), 10));

		var result = flow.captureField(session, new CallerInput.Speech("2027-05-16"));

		assertThat(result).isEqualTo(new CaptureResult.CapacityShortage());
		assertThat(draft.getReservationDate()).isEqualTo(LocalDate.parse("2027-05-16"));
	}

	@Test
	void correctingTimeRechecksCapacityAndHandsOffOnShortage() {
		var session = atStep(CurrentStep.ARRIVAL_TIME);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		draft.setCapturePurpose(CapturePurpose.CORRECTION);
		draft.setReservationDate(LocalDate.parse("2027-05-15"));
		draft.setArrivalTime(LocalTime.parse("21:00"));
		draft.setPartySize((short) 10);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));
		when(availabilityService.checkPartyFit(any(), any(), anyInt()))
			.thenReturn(new PartyFitResult.InsufficientCapacity(
				CapacitySummary.fromOccupied(DiningSession.LUNCH, 28), 10));

		var result = flow.captureField(session, new CallerInput.Speech("14:00"));

		assertThat(result).isEqualTo(new CaptureResult.CapacityShortage());
		assertThat(draft.getArrivalTime()).isEqualTo(LocalTime.parse("14:00"));
	}

	@Test
	void correctingDateToTodayRejectsPassedTime() {
		var session = atStep(CurrentStep.RESERVATION_DATE);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		draft.setCapturePurpose(CapturePurpose.CORRECTION);
		draft.setReservationDate(LocalDate.parse("2027-05-15"));
		draft.setArrivalTime(LocalTime.parse("13:00"));
		draft.setPartySize((short) 4);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));

		var result = flow.captureField(session, new CallerInput.Speech("hoy"));

		assertThat(result).isEqualTo(new CaptureResult.Prompt(
			CallerInputRetryMessage.RETRY_TODAY_PAST_HOUR.text() + " " + CurrentStep.ARRIVAL_TIME.getPrompt()));
		assertThat(draft.getReservationDate()).isEqualTo(LocalDate.parse("2027-05-14"));
		assertThat(session.getCurrentStep()).isEqualTo(CurrentStep.ARRIVAL_TIME);
	}

	@Test
	void acceptedDinnerOfferRejectsLunchTimeAndKeepsTheOriginalPartySize() {
		var session = atStep(CurrentStep.OFFERING_SAME_DATE_SERVICE);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		var date = LocalDate.parse("2027-05-15");
		draft.setReservationDate(date);
		draft.setArrivalTime(LocalTime.parse("14:00"));
		draft.setPartySize((short) 4);
		draft.setFirstName("Fictional");
		draft.setLastName("Guest");
		draft.setPhoneNumber("+34600000000");
		draft.setSmsCapability(SmsEligibility.CAN_RECEIVE_SMS);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));
		when(availabilityService.checkPartyFit(date, LocalTime.parse("21:00"), 4))
			.thenReturn(new PartyFitResult.Fits(CapacitySummary.fromOccupied(DiningSession.DINNER, 0)));

		flow.resumeCapture(session, CapturePurpose.ALTERNATIVE_TIME);
		var wrongService = flow.captureField(session, new CallerInput.Speech("14:30"));

		assertThat(wrongService).isInstanceOf(CaptureResult.Prompt.class);
		assertThat(((CaptureResult.Prompt) wrongService).text())
			.startsWith(CallerInputRetryMessage.INVALID_ALTERNATIVE_TIME.text());
		assertThat(draft.getStepAttempts()).isEqualTo(1);
		assertThat(draft.getArrivalTime()).isEqualTo(LocalTime.parse("14:00"));

		var acceptedTime = flow.captureField(session, new CallerInput.Speech("21:00"));

		assertThat(acceptedTime).isEqualTo(new CaptureResult.SummaryReady());
		assertThat(draft.getPartySize()).isEqualTo((short) 4);
		assertThat(draft.getStepAttempts()).isZero();
		verify(availabilityService).checkPartyFit(date, LocalTime.parse("21:00"), 4);
	}

	@Test
	void acceptedLunchOfferContinuesWithFirstMissingFieldWithoutRepeatingPartySize() {
		var session = atStep(CurrentStep.OFFERING_SAME_DATE_SERVICE);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		var date = LocalDate.parse("2027-05-15");
		draft.setReservationDate(date);
		draft.setArrivalTime(LocalTime.parse("21:00"));
		draft.setPartySize((short) 4);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));
		when(availabilityService.checkPartyFit(date, LocalTime.parse("14:00"), 4))
			.thenReturn(new PartyFitResult.Fits(CapacitySummary.fromOccupied(DiningSession.LUNCH, 0)));

		flow.resumeCapture(session, CapturePurpose.ALTERNATIVE_TIME);
		var result = flow.captureField(session, new CallerInput.Speech("14:00"));

		assertThat(result).isEqualTo(new CaptureResult.Prompt(CurrentStep.FIRST_NAME.getPrompt()));
		assertThat(session.getCurrentStep()).isEqualTo(CurrentStep.FIRST_NAME);
		assertThat(draft.getPartySize()).isEqualTo((short) 4);
	}

	@Test
	void alternativeDateReusesKnownFieldsAfterCapacityIsRechecked() {
		var session = atStep(CurrentStep.OFFERING_SAME_DATE_SERVICE);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		var newDate = LocalDate.parse("2027-05-16");
		draft.setReservationDate(LocalDate.parse("2027-05-15"));
		draft.setArrivalTime(LocalTime.parse("21:00"));
		draft.setPartySize((short) 4);
		draft.setFirstName("Fictional");
		draft.setLastName("Guest");
		draft.setPhoneNumber("+34600000000");
		draft.setSmsCapability(SmsEligibility.CAN_RECEIVE_SMS);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));
		when(availabilityService.checkPartyFit(newDate, LocalTime.parse("21:00"), 4))
			.thenReturn(new PartyFitResult.Fits(CapacitySummary.fromOccupied(DiningSession.DINNER, 0)));

		flow.resumeCapture(session, CapturePurpose.ALTERNATIVE_DATE);
		var result = flow.captureField(session, new CallerInput.Speech("2027-05-16"));

		assertThat(result).isEqualTo(new CaptureResult.SummaryReady());
		assertThat(draft.getArrivalTime()).isEqualTo(LocalTime.parse("21:00"));
		assertThat(draft.getPartySize()).isEqualTo((short) 4);
		assertThat(draft.getAlternativeDatesUsed()).isEqualTo(1);
		verify(availabilityService).checkPartyFit(newDate, LocalTime.parse("21:00"), 4);
	}

	@Test
	void repeatingTheCurrentDateDoesNotConsumeAnAlternativeDate() {
		var session = atStep(CurrentStep.OFFERING_SAME_DATE_SERVICE);
		var draft = VoiceReservationDraft.create(SESSION_ID);
		var currentDate = LocalDate.parse("2027-05-15");
		var newDate = LocalDate.parse("2027-05-16");
		draft.setReservationDate(currentDate);
		draft.setArrivalTime(LocalTime.parse("21:00"));
		draft.setPartySize((short) 4);
		when(draftRepository.findBySessionId(any())).thenReturn(Optional.of(draft));
		when(availabilityService.checkPartyFit(newDate, LocalTime.parse("21:00"), 4))
			.thenReturn(new PartyFitResult.Fits(CapacitySummary.fromOccupied(DiningSession.DINNER, 0)));

		flow.resumeCapture(session, CapturePurpose.ALTERNATIVE_DATE);
		var repeated = flow.captureField(session, new CallerInput.Speech("2027-05-15"));

		assertThat(repeated).isEqualTo(new CaptureResult.Prompt(
			CallerInputRetryMessage.SAME_ALTERNATIVE_DATE.text() + " " + CurrentStep.RESERVATION_DATE.getPrompt()));
		assertThat(draft.getAlternativeDatesUsed()).isZero();
		assertThat(draft.getStepAttempts()).isEqualTo(1);
		assertThat(draft.getReservationDate()).isEqualTo(currentDate);

		flow.captureField(session, new CallerInput.Speech("2027-05-16"));
		assertThat(draft.getAlternativeDatesUsed()).isEqualTo(1);
		assertThat(draft.getReservationDate()).isEqualTo(newDate);
	}

	private static VoiceCallSession newSession() {
		VoiceCallSession session = VoiceCallSession.create("call-leg-uuid", "conversation-uuid");
		ReflectionTestUtils.setField(session, "id", SESSION_ID);
		return session;
	}

	private static VoiceCallSession atStep(CurrentStep step) {
		var session = newSession();
		session.setCurrentStep(step);
		return session;
	}
}
