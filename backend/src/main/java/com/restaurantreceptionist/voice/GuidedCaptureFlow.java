package com.restaurantreceptionist.voice;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.restaurantreceptionist.availability.AvailabilityService;
import com.restaurantreceptionist.availability.ArrivalWindows;
import com.restaurantreceptionist.availability.PartyFitResult;
import com.restaurantreceptionist.availability.ServiceCapacity;
import com.restaurantreceptionist.notifications.SmsEligibility;
import com.restaurantreceptionist.reservations.DiningSession;
import com.restaurantreceptionist.reservations.ReservationField;


@Service
public class GuidedCaptureFlow {

	private final VoiceReservationDraftRepository draftRepository;
	private final AvailabilityService availabilityService;
	private final Clock clock;

	public GuidedCaptureFlow(VoiceReservationDraftRepository draftRepository,
			AvailabilityService availabilityService, Clock clock) {
		this.draftRepository = draftRepository;
		this.availabilityService = availabilityService;
		this.clock = clock;
	}

	@Transactional
	public CaptureResult resumeCapture(VoiceCallSession session, CapturePurpose purpose) {

		CurrentStep target = CurrentStep.fromCapturePurpose(purpose)
			.orElseThrow(() -> new IllegalArgumentException(
				"Purpose " + purpose + " has no fixed starting step; use resumeCorrection for CORRECTION"));

		VoiceReservationDraft draft = purpose == CapturePurpose.INITIAL
			? getOrCreateDraft(session)
			: requireDraft(session);

		draft.resumeCaptureFor(purpose);
		session.setCurrentStep(target);

		return new CaptureResult.Prompt(target.getPrompt());
	}

	@Transactional
	public CaptureResult resumeCorrection(VoiceCallSession session, ReservationField field) {
		CurrentStep target = CurrentStep.fromReservationField(field);
		VoiceReservationDraft draft = requireDraft(session);
		draft.resumeCaptureFor(CapturePurpose.CORRECTION);
		session.setCurrentStep(target);
		return new CaptureResult.Prompt(target.getPrompt());
	}

	@Transactional
	public CaptureResult captureField(VoiceCallSession session, CallerInput input) {
		CurrentStep step = session.getCurrentStep();
		VoiceReservationDraft draft = requireDraft(session);
		return switch (input) {
			case CallerInput.ProviderError ignored -> handleProviderError(draft, step);
			case CallerInput.NoInput ignored -> handleFailedAttempt(draft, step, CallerInputRetryMessage.RETRY_STEP);
			case CallerInput.Speech(String text) -> handleSpeech(session, draft, step, text);
		};
	}

	private CaptureResult handleProviderError(VoiceReservationDraft draft, CurrentStep step) {
		TechnicalFailureAction action = TechnicalFailureAction.after(draft.getConsecutiveTechnicalFailures());
		draft.incrementTechnicalFailures();
		return action == TechnicalFailureAction.END_CALL
			? new CaptureResult.EndedWithoutReservation(VoiceFailureMessage.END_CALL.text())
			: new CaptureResult.Prompt(VoiceFailureMessage.RETRY_STEP.text() + " " + step.getPrompt());
	}

	private CaptureResult handleFailedAttempt(VoiceReservationDraft draft, CurrentStep step, CallerInputRetryMessage failureMessage) {
		draft.incrementStepAttempts();
		if (draft.isStepAttemptsAtMax()) {
			return new CaptureResult.EndedWithoutReservation(CallerInputRetryMessage.END_CALL.text());
		}
		return new CaptureResult.Prompt(failureMessage.text() + " " + step.getPrompt());
	}

	private CaptureResult afterSuccessfulCapture(VoiceCallSession session, VoiceReservationDraft draft, CurrentStep nextStep) {
		if (draft.getCapturePurpose() == CapturePurpose.CORRECTION) {
			return new CaptureResult.SummaryReady();
		}
		if (draft.getCapturePurpose() == CapturePurpose.ALTERNATIVE_DATE
				|| draft.getCapturePurpose() == CapturePurpose.ALTERNATIVE_TIME) {
			CurrentStep missing = firstMissingStep(draft);
			if (missing == null) {
				return new CaptureResult.SummaryReady();
			}
			session.setCurrentStep(missing);
			return new CaptureResult.Prompt(missing.getPrompt());
		}
		session.setCurrentStep(nextStep);
		return new CaptureResult.Prompt(nextStep.getPrompt());
	}

	private static CurrentStep firstMissingStep(VoiceReservationDraft draft) {
		if (draft.getReservationDate() == null) {
			return CurrentStep.RESERVATION_DATE;
		}
		if (draft.getArrivalTime() == null) {
			return CurrentStep.ARRIVAL_TIME;
		}
		if (draft.getPartySize() == null) {
			return CurrentStep.PARTY_SIZE;
		}
		if (draft.getFirstName() == null) {
			return CurrentStep.FIRST_NAME;
		}
		if (draft.getLastName() == null) {
			return CurrentStep.LAST_NAME;
		}
		if (draft.getPhoneNumber() == null) {
			return CurrentStep.PHONE_NUMBER;
		}
		return draft.getSmsCapability() == null ? CurrentStep.SMS_CAPABILITY : null;
	}

	private CaptureResult revalidateAfterDateOrTimeChange(VoiceCallSession session, VoiceReservationDraft draft, CurrentStep nextStep) {
		LocalDate date = draft.getReservationDate();
		LocalTime time = draft.getArrivalTime();

		if (draft.reservationForTodayAtPastHour(clock)) {
			session.setCurrentStep(CurrentStep.ARRIVAL_TIME);
			return new CaptureResult.Prompt(
				CallerInputRetryMessage.RETRY_TODAY_PAST_HOUR.text() + " " + CurrentStep.ARRIVAL_TIME.getPrompt());
		}

		Short partySize = draft.getPartySize();

		if (draft.hasDateTimeAndPartySize()) {
			PartyFitResult fit = availabilityService.checkPartyFit(date, time, partySize.intValue());
			if (fit instanceof PartyFitResult.InsufficientCapacity) {
				return new CaptureResult.CapacityShortage();
			}
		}

		return afterSuccessfulCapture(session, draft, nextStep);
	}

	private CaptureResult handleSpeech(VoiceCallSession session, VoiceReservationDraft draft, CurrentStep step, String text) {
		return switch (step) {
			case RESERVATION_DATE -> applyDate(session, draft, text);
			case ARRIVAL_TIME -> applyTime(session, draft, text);
			case PARTY_SIZE -> applyPartySize(session, draft, text);
			case FIRST_NAME -> applyFirstName(session, draft, text);
			case LAST_NAME -> applyLastName(session, draft, text);
			case PHONE_NUMBER -> applyPhone(session, draft, text);
			case SMS_CAPABILITY -> applySmsCapability(draft, text);
			case INITIAL_GREETING, FINAL_CONFIRMATION, OFFERING_SAME_DATE_SERVICE, CORRECTION_FIELD ->
				throw new IllegalStateException("Guided capture is not the owner of step " + step);
		};
	}

	private CaptureResult applyDate(VoiceCallSession session, VoiceReservationDraft draft, String text) {
		LocalDate today = LocalDate.now(clock);
		Optional<LocalDate> parsed = CaptureParsers.parseDate(text, today);
		if (parsed.isEmpty()) {
			return handleFailedAttempt(draft, CurrentStep.RESERVATION_DATE, CallerInputRetryMessage.RETRY_STEP);
		}
		if (parsed.get().isBefore(today)) {
			return handleFailedAttempt(draft, CurrentStep.RESERVATION_DATE, CallerInputRetryMessage.RETRY_PAST_DATE);
		}
		if (draft.getCapturePurpose() == CapturePurpose.ALTERNATIVE_DATE
				&& parsed.get().equals(draft.getReservationDate())) {
			return handleFailedAttempt(draft, CurrentStep.RESERVATION_DATE,
				CallerInputRetryMessage.SAME_ALTERNATIVE_DATE);
		}
		if (draft.getCapturePurpose() == CapturePurpose.ALTERNATIVE_DATE) {
			draft.setAlternativeDatesUsed(draft.getAlternativeDatesUsed() + 1);
		}
		draft.setReservationDate(parsed.get());
		draft.clearAttemptsAndFailures();
		return revalidateAfterDateOrTimeChange(session, draft, CurrentStep.ARRIVAL_TIME);
	}

	private CaptureResult applyTime(VoiceCallSession session, VoiceReservationDraft draft, String text) {
		Optional<LocalTime> parsed = CaptureParsers.parseTime(text);
		if (parsed.isEmpty()) {
			return handleFailedAttempt(draft, CurrentStep.ARRIVAL_TIME, CallerInputRetryMessage.RETRY_STEP);
		}
		if (ArrivalWindows.classify(parsed.get()).isEmpty()) {
			return handleFailedAttempt(draft, CurrentStep.ARRIVAL_TIME, CallerInputRetryMessage.INVALID_ARRIVAL_TIME);
		}
		if (draft.getCapturePurpose() == CapturePurpose.ALTERNATIVE_TIME) {
			DiningSession offeredService = ArrivalWindows.classify(draft.getArrivalTime()).orElseThrow().opposite();
			if (ArrivalWindows.classify(parsed.get()).orElseThrow() != offeredService) {
				return handleFailedAttempt(draft, CurrentStep.ARRIVAL_TIME,
					CallerInputRetryMessage.INVALID_ALTERNATIVE_TIME);
			}
		}

		LocalTime time = parsed.get();
		LocalDate date = draft.getReservationDate();

		if (date != null && date.equals(LocalDate.now(clock)) && !time.isAfter(LocalTime.now(clock))) {
			return handleFailedAttempt(draft, CurrentStep.ARRIVAL_TIME, CallerInputRetryMessage.RETRY_TODAY_PAST_HOUR);
		}

		draft.setArrivalTime(time);
		draft.clearAttemptsAndFailures();
		return revalidateAfterDateOrTimeChange(session, draft, CurrentStep.PARTY_SIZE);
	}

	private CaptureResult applyPartySize(VoiceCallSession session, VoiceReservationDraft draft, String text) {
		Optional<Integer> parsed = CaptureParsers.parsePartySize(text);
		if (parsed.isEmpty()) {
			return handleFailedAttempt(draft, CurrentStep.PARTY_SIZE, CallerInputRetryMessage.RETRY_STEP);
		}
		if (parsed.get() < ServiceCapacity.MIN_PARTY_SIZE || parsed.get() > ServiceCapacity.GUESTS_PER_SERVICE) {
			return handleFailedAttempt(draft, CurrentStep.PARTY_SIZE, CallerInputRetryMessage.INVALID_PARTY_SIZE);
		}
		PartyFitResult fit = availabilityService.checkPartyFit(
			draft.getReservationDate(), draft.getArrivalTime(), parsed.get());
		return switch (fit) {
			case PartyFitResult.Fits ignored -> {
				draft.setPartySize(parsed.get().shortValue());
				draft.clearAttemptsAndFailures();
				yield afterSuccessfulCapture(session, draft, CurrentStep.FIRST_NAME);
			}
			case PartyFitResult.InsufficientCapacity ignored -> {
				draft.setPartySize(parsed.get().shortValue());
				yield new CaptureResult.CapacityShortage();
			}
			case PartyFitResult.InvalidPartySize ignored ->
				handleFailedAttempt(draft, CurrentStep.PARTY_SIZE, CallerInputRetryMessage.INVALID_PARTY_SIZE);
			case PartyFitResult.InvalidArrivalTime ignored ->
				handleFailedAttempt(draft, CurrentStep.PARTY_SIZE, CallerInputRetryMessage.INVALID_ARRIVAL_TIME);
		};
	}

	private CaptureResult applyFirstName(VoiceCallSession session, VoiceReservationDraft draft, String text) {
		if (!CaptureParsers.isName(text)) {
			return handleFailedAttempt(draft, CurrentStep.FIRST_NAME, CallerInputRetryMessage.RETRY_STEP);
		}
		draft.setFirstName(text);
		draft.clearAttemptsAndFailures();
		return afterSuccessfulCapture(session, draft, CurrentStep.LAST_NAME);
	}

	private CaptureResult applyLastName(VoiceCallSession session, VoiceReservationDraft draft, String text) {
		if (!CaptureParsers.isName(text)) {
			return handleFailedAttempt(draft, CurrentStep.LAST_NAME, CallerInputRetryMessage.RETRY_STEP);
		}
		draft.setLastName(text);
		draft.clearAttemptsAndFailures();
		return afterSuccessfulCapture(session, draft, CurrentStep.PHONE_NUMBER);
	}

	private CaptureResult applyPhone(VoiceCallSession session, VoiceReservationDraft draft, String text) {
		Optional<String> normalized = CaptureParsers.parseSpanishPhoneNumber(text);
		if (normalized.isEmpty()) {
			return handleFailedAttempt(draft, CurrentStep.PHONE_NUMBER, CallerInputRetryMessage.RETRY_STEP);
		}
		draft.setPhoneNumber(normalized.get());
		draft.clearAttemptsAndFailures();
		session.setCurrentStep(CurrentStep.SMS_CAPABILITY);
		return new CaptureResult.Prompt(CurrentStep.SMS_CAPABILITY.getPrompt());
	}

	private CaptureResult applySmsCapability(VoiceReservationDraft draft, String text) {
		Optional<SmsEligibility> eligibility = CaptureParsers.parseSmsCapability(text);
		if (eligibility.isEmpty()) {
			return handleFailedAttempt(draft, CurrentStep.SMS_CAPABILITY, CallerInputRetryMessage.RETRY_STEP);
		}
		draft.setSmsCapability(eligibility.get());
		draft.clearAttemptsAndFailures();
		return new CaptureResult.SummaryReady();
	}

	private VoiceReservationDraft getOrCreateDraft(VoiceCallSession session) {
		return draftRepository.findBySessionId(session.getId())
			.orElseGet(() -> draftRepository.save(VoiceReservationDraft.create(session.getId())));
	}

	private VoiceReservationDraft requireDraft(VoiceCallSession session) {
		return draftRepository.findBySessionId(session.getId())
			.orElseThrow(() -> new IllegalStateException("No reservation draft exists for session " + session.getUuid()));
	}
}
