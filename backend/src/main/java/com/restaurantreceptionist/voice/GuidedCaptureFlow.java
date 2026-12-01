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
import com.restaurantreceptionist.notifications.SmsEligibility;
import com.restaurantreceptionist.reservations.ReservationField;

/**
 * Drives the guided field-by-field capture for a telephone reservation (#36).
 *
 * <p>It asks one field at a time in the approved order, counts the RN-05
 * attempts per field, records technical failures without consuming an attempt,
 * and hands control to the confirmation flow (#37) either when capture is
 * complete or when the requested service cannot fit the party.</p>
 *
 * <p>The caller is responsible for an active session, for rendering prompts as
 * NCCOs, and for turning {@link CaptureResult.EndedWithoutReservation} into a
 * terminal transition and draft deletion.</p>
 */
@Service
public class GuidedCaptureFlow {

	private static final int MAX_ATTEMPTS = 3;

	private static final String CONCRETE_DATE_PROMPT =
		"Necesito una fecha concreta, por ejemplo el día y el mes, o hoy o mañana. ¿Para qué día le gustaría reservar?";

	private final VoiceReservationDraftRepository draftRepository;
	private final AvailabilityService availabilityService;
	private final Clock clock;

	public GuidedCaptureFlow(VoiceReservationDraftRepository draftRepository,
			AvailabilityService availabilityService, Clock clock) {
		this.draftRepository = draftRepository;
		this.availabilityService = availabilityService;
		this.clock = clock;
	}

	/**
	 * Resumes capture for the given purpose, positions the session on the target
	 * field, and returns its first prompt.
	 */
	@Transactional
	public CaptureResult resumeCapture(VoiceCallSession session, CapturePurpose purpose) {
		CurrentStep target = CurrentStep.fromCapturePurpose(purpose)
			.orElseThrow(() -> new IllegalArgumentException(
				"Purpose " + purpose + " has no fixed starting step; use resumeCorrection for CORRECTION"));
		VoiceReservationDraft draft = draftForResume(session, purpose);
		draft.positionAt(purpose);
		session.setCurrentStep(target);
		return new CaptureResult.Prompt(prompt(target));
	}

	/**
	 * Resumes capture to correct a single field. The caller has already resolved
	 * which field to change; the draft must exist.
	 */
	@Transactional
	public CaptureResult resumeCorrection(VoiceCallSession session, ReservationField field) {
		CurrentStep target = CurrentStep.fromReservationField(field);
		VoiceReservationDraft draft = requireDraft(session);
		draft.positionAt(CapturePurpose.CORRECTION);
		session.setCurrentStep(target);
		return new CaptureResult.Prompt(prompt(target));
	}

	/**
	 * Applies one caller input to the current capture step.
	 */
	@Transactional
	public CaptureResult captureField(VoiceCallSession session, CallerInput input) {
		CurrentStep step = session.getCurrentStep();
		VoiceReservationDraft draft = requireDraft(session);
		return switch (input) {
			case CallerInput.ProviderError ignored -> handleProviderError(draft);
			case CallerInput.NoInput ignored -> handleFailedAttempt(session, draft, step);
			case CallerInput.Speech(String text) -> handleSpeech(session, draft, step, text);
		};
	}

	private CaptureResult handleProviderError(VoiceReservationDraft draft) {
		draft.incrementTechnicalFailures();
		return TechnicalFailureAction.after(draft.getConsecutiveTechnicalFailures()) == TechnicalFailureAction.END_CALL
			? new CaptureResult.EndedWithoutReservation(VoiceFailureMessage.END_CALL.text())
			: new CaptureResult.Prompt(VoiceFailureMessage.RETRY_STEP.text());
	}

	private CaptureResult handleFailedAttempt(VoiceCallSession session, VoiceReservationDraft draft, CurrentStep step) {
		draft.incrementStepAttempts();
		if (draft.getStepAttempts() >= MAX_ATTEMPTS) {
			return new CaptureResult.EndedWithoutReservation(VoiceFailureMessage.END_CALL.text());
		}
		return new CaptureResult.Prompt(VoiceFailureMessage.RETRY_STEP.text() + " " + prompt(step));
	}

	private CaptureResult handleSpeech(VoiceCallSession session, VoiceReservationDraft draft, CurrentStep step, String text) {
		return switch (step) {
			case RESERVATION_DATE -> applyDate(session, draft, text);
			case ARRIVAL_TIME -> applyTime(session, draft, text);
			case PARTY_SIZE -> applyPartySize(session, draft, text);
			case FIRST_NAME -> applyName(session, draft, text, true);
			case LAST_NAME -> applyName(session, draft, text, false);
			case PHONE_NUMBER -> applyPhone(session, draft, text);
			case SMS_CAPABILITY -> applySmsCapability(session, draft, text);
			case INITIAL_GREETING, FINAL_CONFIRMATION ->
				throw new IllegalStateException("Guided capture is not the owner of step " + step);
		};
	}

	private CaptureResult applyDate(VoiceCallSession session, VoiceReservationDraft draft, String text) {
		LocalDate today = LocalDate.now(clock);
		Optional<LocalDate> parsed = CaptureParsers.parseDate(text, today);
		if (parsed.isEmpty()) {
			if (CaptureParsers.isWeekdayPhrase(text)) {
				return new CaptureResult.Prompt(CONCRETE_DATE_PROMPT);
			}
			return handleFailedAttempt(session, draft, CurrentStep.RESERVATION_DATE);
		}
		if (parsed.get().isBefore(today)) {
			return handleFailedAttempt(session, draft, CurrentStep.RESERVATION_DATE);
		}
		draft.setReservationDate(parsed.get());
		draft.clearAttemptsAndFailures();
		session.setCurrentStep(CurrentStep.ARRIVAL_TIME);
		return new CaptureResult.Prompt(prompt(CurrentStep.ARRIVAL_TIME));
	}

	private CaptureResult applyTime(VoiceCallSession session, VoiceReservationDraft draft, String text) {
		Optional<LocalTime> parsed = CaptureParsers.parseTime(text);
		if (parsed.isEmpty() || ArrivalWindows.classify(parsed.get()).isEmpty()) {
			return handleFailedAttempt(session, draft, CurrentStep.ARRIVAL_TIME);
		}
		LocalTime time = parsed.get();
		LocalDate date = draft.getReservationDate();
		if (date != null && date.equals(LocalDate.now(clock)) && !time.isAfter(LocalTime.now(clock))) {
			return handleFailedAttempt(session, draft, CurrentStep.ARRIVAL_TIME);
		}
		draft.setArrivalTime(time);
		draft.clearAttemptsAndFailures();
		session.setCurrentStep(CurrentStep.PARTY_SIZE);
		return new CaptureResult.Prompt(prompt(CurrentStep.PARTY_SIZE));
	}

	private CaptureResult applyPartySize(VoiceCallSession session, VoiceReservationDraft draft, String text) {
		Optional<Integer> parsed = CaptureParsers.parsePartySize(text);
		if (parsed.isEmpty()) {
			return handleFailedAttempt(session, draft, CurrentStep.PARTY_SIZE);
		}
		PartyFitResult fit = availabilityService.checkPartyFit(
			draft.getReservationDate(), draft.getArrivalTime(), parsed.get());
		return switch (fit) {
			case PartyFitResult.Fits ignored -> {
				draft.setPartySize(parsed.get().shortValue());
				draft.clearAttemptsAndFailures();
				session.setCurrentStep(CurrentStep.FIRST_NAME);
				yield new CaptureResult.Prompt(prompt(CurrentStep.FIRST_NAME));
			}
			case PartyFitResult.InsufficientCapacity ignored -> {
				draft.setPartySize(parsed.get().shortValue());
				yield new CaptureResult.CapacityShortage();
			}
			case PartyFitResult.InvalidPartySize ignored ->
				handleFailedAttempt(session, draft, CurrentStep.PARTY_SIZE);
			case PartyFitResult.InvalidArrivalTime ignored ->
				handleFailedAttempt(session, draft, CurrentStep.PARTY_SIZE);
		};
	}

	private CaptureResult applyName(VoiceCallSession session, VoiceReservationDraft draft, String text, boolean first) {
		if (!CaptureParsers.isName(text)) {
			CurrentStep step = first ? CurrentStep.FIRST_NAME : CurrentStep.LAST_NAME;
			return handleFailedAttempt(session, draft, step);
		}
		if (first) {
			draft.setFirstName(text);
			draft.clearAttemptsAndFailures();
			session.setCurrentStep(CurrentStep.LAST_NAME);
			return new CaptureResult.Prompt(prompt(CurrentStep.LAST_NAME));
		}
		draft.setLastName(text);
		draft.clearAttemptsAndFailures();
		session.setCurrentStep(CurrentStep.PHONE_NUMBER);
		return new CaptureResult.Prompt(prompt(CurrentStep.PHONE_NUMBER));
	}

	private CaptureResult applyPhone(VoiceCallSession session, VoiceReservationDraft draft, String text) {
		if (!CaptureParsers.isSpanishPhoneNumber(text)) {
			return handleFailedAttempt(session, draft, CurrentStep.PHONE_NUMBER);
		}
		draft.setPhoneNumber(text);
		draft.clearAttemptsAndFailures();
		session.setCurrentStep(CurrentStep.SMS_CAPABILITY);
		return new CaptureResult.Prompt(prompt(CurrentStep.SMS_CAPABILITY));
	}

	private CaptureResult applySmsCapability(VoiceCallSession session, VoiceReservationDraft draft, String text) {
		SmsEligibility eligibility = CaptureParsers.parseSmsCapability(text);
		draft.setSmsCapability(eligibility);
		draft.setStepAttempts(0);
		draft.setConsecutiveTechnicalFailures(0);
		return new CaptureResult.SummaryReady();
	}

	/**
	 * Only the initial capture creates a draft; every other purpose re-enters an
	 * in-progress capture and must find one already present.
	 */
	private VoiceReservationDraft draftForResume(VoiceCallSession session, CapturePurpose purpose) {
		return purpose == CapturePurpose.INITIAL ? getOrCreateDraft(session) : requireDraft(session);
	}

	private VoiceReservationDraft getOrCreateDraft(VoiceCallSession session) {
		return draftRepository.findBySessionId(session.getId())
			.orElseGet(() -> draftRepository.save(VoiceReservationDraft.create(session.getId())));
	}

	private VoiceReservationDraft requireDraft(VoiceCallSession session) {
		return draftRepository.findBySessionId(session.getId())
			.orElseThrow(() -> new IllegalStateException("No reservation draft exists for session " + session.getUuid()));
	}

	private static String prompt(CurrentStep step) {
		return switch (step) {
			case RESERVATION_DATE -> "¿Para qué día le gustaría reservar?";
			case ARRIVAL_TIME -> "¿A qué hora le gustaría que fuera la reserva?";
			case PARTY_SIZE -> "¿Para cuántas personas será la reserva?";
			case FIRST_NAME -> "¿Cuál es su nombre?";
			case LAST_NAME -> "¿Cuáles son sus apellidos?";
			case PHONE_NUMBER -> "Por favor, dígame un número de teléfono de contacto de España.";
			case SMS_CAPABILITY -> "¿Puede recibir mensajes de texto, SMS, en este número? Por favor, responda sí o no.";
			case INITIAL_GREETING, FINAL_CONFIRMATION ->
				throw new IllegalStateException("No capture prompt for step " + step);
		};
	}
}
