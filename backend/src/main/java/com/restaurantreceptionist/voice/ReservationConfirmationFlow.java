package com.restaurantreceptionist.voice;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.restaurantreceptionist.availability.AvailabilityService;
import com.restaurantreceptionist.availability.ArrivalWindows;
import com.restaurantreceptionist.availability.SameDateAlternativeResult;
import com.restaurantreceptionist.notifications.SmsEligibility;
import com.restaurantreceptionist.reservations.ConfirmedReservationCommand;
import com.restaurantreceptionist.reservations.DiningSession;
import com.restaurantreceptionist.reservations.ReservationCreationResult;
import com.restaurantreceptionist.reservations.ReservationCreationService;
import com.restaurantreceptionist.reservations.ReservationField;

/**
 * Final confirmation and same-date alternative flow of the telephone reservation (#37).
 *
 * <p>Every method runs inside the {@code /input} transaction, so creating the reservation, completing the session, deleting the draft, and publishing {@link TelephoneReservationConfirmed} commit or roll back together (RN-06).</p>
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class ReservationConfirmationFlow {

	static final int MAX_CORRECTION_ROUNDS = 2;

	private static final Logger log = LoggerFactory.getLogger(ReservationConfirmationFlow.class);

	private final VoiceReservationDraftRepository draftRepository;
	private final AvailabilityService availabilityService;
	private final ReservationCreationService reservationCreationService;
	private final VoiceCallSessionService voiceCallSessionService;
	private final GuidedCaptureFlow guidedCaptureFlow;
	private final ApplicationEventPublisher eventPublisher;
	private final Clock clock;

	public ReservationConfirmationFlow(VoiceReservationDraftRepository draftRepository, AvailabilityService availabilityService, ReservationCreationService reservationCreationService, VoiceCallSessionService voiceCallSessionService, GuidedCaptureFlow guidedCaptureFlow, ApplicationEventPublisher eventPublisher, Clock clock) {
		this.draftRepository = draftRepository;
		this.availabilityService = availabilityService;
		this.reservationCreationService = reservationCreationService;
		this.voiceCallSessionService = voiceCallSessionService;
		this.guidedCaptureFlow = guidedCaptureFlow;
		this.eventPublisher = eventPublisher;
		this.clock = clock;
	}

	public CaptureResult startConfirmation(VoiceCallSession session) {
		VoiceReservationDraft draft = requireDraft(session);
		consumeCorrectionRound(draft);
		draft.clearAttemptsAndFailures();
		session.setCurrentStep(CurrentStep.FINAL_CONFIRMATION);
		return new CaptureResult.Prompt(readback(draft));
	}

	public CaptureResult handleConfirmation(VoiceCallSession session, CallerInput input) {
		VoiceReservationDraft draft = requireDraft(session);
		return switch (input) {
			case CallerInput.ProviderError ignored ->
				retryAfterTechnicalFailure(draft, VoiceFailureMessage.RETRY_CONFIRMATION, readback(draft));
			case CallerInput.NoInput ignored ->
				retryAfterCallerAttempt(draft, CallerInputRetryMessage.RETRY_CONFIRMATION, readback(draft));
			case CallerInput.Speech(String text) -> switch (ReadbackAnswer.classify(text)) {
				case CONFIRM -> confirm(session, draft);
				case CORRECT -> askCorrectionField(session, draft);
				case REFUSE -> new CaptureResult.EndedWithoutReservation(ConfirmationFlowMessage.REFUSED.text());
				case NOT_UNDERSTOOD ->
					retryAfterCallerAttempt(draft, CallerInputRetryMessage.RETRY_CONFIRMATION, readback(draft));
			};
		};
	}

	public CaptureResult handleCorrectionField(VoiceCallSession session, CallerInput input) {
		VoiceReservationDraft draft = requireDraft(session);
		String question = ConfirmationFlowMessage.ASK_CORRECTION_FIELD.text();
		return switch (input) {
			case CallerInput.ProviderError ignored ->
				retryAfterTechnicalFailure(draft, VoiceFailureMessage.RETRY_STEP, question);
			case CallerInput.NoInput ignored ->
				retryAfterCallerAttempt(draft, CallerInputRetryMessage.RETRY_STEP, question);
			case CallerInput.Speech(String text) when ReadbackAnswer.classify(text) == ReadbackAnswer.REFUSE ->
				new CaptureResult.EndedWithoutReservation(ConfirmationFlowMessage.REFUSED.text());
			case CallerInput.Speech(String text) -> CorrectionFieldAnswer.classify(text)
				.map(field -> guidedCaptureFlow.resumeCorrection(session, field))
				.orElseGet(() -> retryAfterCallerAttempt(draft, CallerInputRetryMessage.RETRY_STEP, question));
		};
	}

	public CaptureResult startAlternative(VoiceCallSession session) {
		VoiceReservationDraft draft = requireDraft(session);
		consumeCorrectionRound(draft);
		boolean alreadyOffered = draft.getReservationDate().equals(draft.getSameDateOfferDate());
		return nextAlternative(session, draft, alreadyOffered);
	}

	public CaptureResult handleAlternative(VoiceCallSession session, CallerInput input) {
		VoiceReservationDraft draft = requireDraft(session);
		return switch (input) {
			case CallerInput.ProviderError ignored ->
				retryAfterTechnicalFailure(draft, VoiceFailureMessage.RETRY_STEP, offer(draft));
			case CallerInput.NoInput ignored ->
				retryAfterCallerAttempt(draft, CallerInputRetryMessage.RETRY_CONFIRMATION, offer(draft));
			case CallerInput.Speech(String text) -> switch (OfferAnswer.classify(text)) {
				case ACCEPT -> hasFutureArrivalTime(draft.getReservationDate(), fullService(draft).opposite())
					? guidedCaptureFlow.resumeCapture(session, CapturePurpose.ALTERNATIVE_TIME)
					: nextAlternative(session, draft, true);
				case DECLINE -> nextAlternative(session, draft, true);
				case REFUSE -> new CaptureResult.EndedWithoutReservation(ConfirmationFlowMessage.REFUSED.text());
				case NOT_UNDERSTOOD ->
					retryAfterCallerAttempt(draft, CallerInputRetryMessage.RETRY_CONFIRMATION, offer(draft));
			};
		};
	}

	/**
	 * The current #37 question, unchanged, for a repeated answer webhook or a stale turn token. Counts nothing.
	 */
	public String currentPrompt(VoiceCallSession session) {
		VoiceReservationDraft draft = requireDraft(session);
		return switch (session.getCurrentStep()) {
			case FINAL_CONFIRMATION -> readback(draft);
			case OFFERING_SAME_DATE_SERVICE -> offer(draft);
			case CORRECTION_FIELD -> ConfirmationFlowMessage.ASK_CORRECTION_FIELD.text();
			case INITIAL_GREETING, RESERVATION_DATE, ARRIVAL_TIME, PARTY_SIZE, FIRST_NAME, LAST_NAME, PHONE_NUMBER,
				 SMS_CAPABILITY -> throw new IllegalStateException("The confirmation flow does not own step " + session.getCurrentStep());
		};
	}

	private static void consumeCorrectionRound(VoiceReservationDraft draft) {
		if (draft.getCapturePurpose() == CapturePurpose.CORRECTION) {
			draft.setCorrectionRoundsUsed(draft.getCorrectionRoundsUsed() + 1);
			draft.setCapturePurpose(null);
		}
	}

	private CaptureResult confirm(VoiceCallSession session, VoiceReservationDraft draft) {
		SmsEligibility smsEligibility = Objects.requireNonNullElse(draft.getSmsCapability(), SmsEligibility.UNKNOWN);
		return switch (reservationCreationService.create(command(draft))) {
			case ReservationCreationResult.Created created -> {
				voiceCallSessionService.completeWithReservation(session, created.reservationId());
				eventPublisher.publishEvent(new TelephoneReservationConfirmed(created.reservationId(), smsEligibility));
				yield new CaptureResult.Completed(ConfirmationFlowMessage.CONFIRMED.text());
			}
			case ReservationCreationResult.InsufficientCapacity ignored -> startAlternative(session);
			case ReservationCreationResult.InvalidData invalid -> afterInvalidData(session, draft, invalid);
		};
	}

	private static CaptureResult askCorrectionField(VoiceCallSession session, VoiceReservationDraft draft) {
		if (draft.getCorrectionRoundsUsed() >= MAX_CORRECTION_ROUNDS) {
			return new CaptureResult.EndedWithoutReservation(ConfirmationFlowMessage.CORRECTIONS_EXHAUSTED.text());
		}
		draft.clearAttemptsAndFailures();
		session.setCurrentStep(CurrentStep.CORRECTION_FIELD);
		return new CaptureResult.Prompt(ConfirmationFlowMessage.ASK_CORRECTION_FIELD.text());
	}

	private CaptureResult afterInvalidData(VoiceCallSession session, VoiceReservationDraft draft, ReservationCreationResult.InvalidData invalid) {
		return switch (invalid.reason()) {
			case PAST_DATE ->
				recaptureExpiredValue(session, draft, invalid.field(), CallerInputRetryMessage.RETRY_PAST_DATE);
			case TIME_NOT_IN_FUTURE ->
				recaptureExpiredValue(session, draft, invalid.field(), CallerInputRetryMessage.RETRY_TODAY_PAST_HOUR);
			case MISSING, INVALID_FORMAT, OUTSIDE_ARRIVAL_WINDOW, OUT_OF_RANGE -> {
				log.warn("Final validation rejected a captured field; ending the call without a reservation (uuid={}, field={}, reason={})",
					session.getUuid(), invalid.field(), invalid.reason());
				yield new CaptureResult.EndedWithoutReservation(VoiceFailureMessage.END_CALL.text());
			}
		};
	}

	/**
	 * Captures again a value that expired while the call was in progress (RN-03).
	 *
	 * <p>The caller did not ask for this change, so it must not consume a correction round (RN-04). The round is credited here and taken back by {@link #consumeCorrectionRound} when the new value is applied, so the counter may be -1 between turns.</p>
	 */
	private CaptureResult recaptureExpiredValue(VoiceCallSession session, VoiceReservationDraft draft, ReservationField field, CallerInputRetryMessage reason) {
		draft.setCorrectionRoundsUsed(draft.getCorrectionRoundsUsed() - 1);
		return prefixed(reason.text(), guidedCaptureFlow.resumeCorrection(session, field));
	}

	private CaptureResult nextAlternative(VoiceCallSession session, VoiceReservationDraft draft, boolean otherServiceAlreadyOffered) {
		boolean otherServiceAvailable = !otherServiceAlreadyOffered
			&& hasFutureArrivalTime(draft.getReservationDate(), fullService(draft).opposite())
			&& availabilityService.findSameDateAlternative(draft.getReservationDate(), fullService(draft),
			draft.getPartySize()) instanceof SameDateAlternativeResult.Available;

		return switch (AlternativeAction.next(otherServiceAvailable, otherServiceAlreadyOffered,
			draft.getAlternativeDatesUsed())) {
			case OFFER_OTHER_SERVICE -> {
				draft.setSameDateOfferDate(draft.getReservationDate());
				draft.clearAttemptsAndFailures();
				session.setCurrentStep(CurrentStep.OFFERING_SAME_DATE_SERVICE);
				yield new CaptureResult.Prompt(offer(draft));
			}
			case ASK_FOR_ANOTHER_DATE -> {
				yield prefixed(ConfirmationFlowMessage.ANOTHER_DATE.text(),
					guidedCaptureFlow.resumeCapture(session, CapturePurpose.ALTERNATIVE_DATE));
			}
			case END_CALL -> new CaptureResult.EndedWithoutReservation(ConfirmationFlowMessage.NO_ALTERNATIVE_LEFT.text());
		};
	}

	private boolean hasFutureArrivalTime(LocalDate date, DiningSession service) {
		LocalDate today = LocalDate.now(clock);
		if (date.isBefore(today)) {
			return false;
		}
		if (date.isAfter(today)) {
			return true;
		}
		LocalTime lastArrival = service == DiningSession.LUNCH
			? ArrivalWindows.LUNCH_END : ArrivalWindows.DINNER_END;
		return LocalTime.now(clock).isBefore(lastArrival);
	}

	private static CaptureResult retryAfterCallerAttempt(VoiceReservationDraft draft, CallerInputRetryMessage message, String question) {
		draft.incrementStepAttempts();
		if (draft.isStepAttemptsAtMax()) {
			return new CaptureResult.EndedWithoutReservation(CallerInputRetryMessage.END_CALL.text());
		}
		return new CaptureResult.Prompt(message.text() + " " + question);
	}

	private static CaptureResult retryAfterTechnicalFailure(VoiceReservationDraft draft, VoiceFailureMessage message, String question) {
		TechnicalFailureAction action = TechnicalFailureAction.after(draft.getConsecutiveTechnicalFailures());
		draft.incrementTechnicalFailures();
		return switch (action) {
			case REPEAT_STEP -> new CaptureResult.Prompt(message.text() + " " + question);
			case END_CALL -> new CaptureResult.EndedWithoutReservation(VoiceFailureMessage.END_CALL.text());
		};
	}

	private static CaptureResult prefixed(String prefix, CaptureResult result) {
		return result instanceof CaptureResult.Prompt(String text)
			? new CaptureResult.Prompt(prefix + " " + text)
			: result;
	}

	private static String offer(VoiceReservationDraft draft) {
		return SameDateOfferQuestion.text(fullService(draft), draft.getPartySize());
	}

	private static DiningSession fullService(VoiceReservationDraft draft) {
		return ArrivalWindows.classify(draft.getArrivalTime()).orElseThrow();
	}

	private static String readback(VoiceReservationDraft draft) {
		return ConfirmationReadback.text(command(draft));
	}

	private static ConfirmedReservationCommand command(VoiceReservationDraft draft) {
		return new ConfirmedReservationCommand(draft.getFirstName(), draft.getLastName(), draft.getPhoneNumber(),
			draft.getReservationDate(), draft.getArrivalTime(), draft.getPartySize());
	}

	private VoiceReservationDraft requireDraft(VoiceCallSession session) {
		return draftRepository.findBySessionId(session.getId())
			.orElseThrow(() -> new IllegalStateException("No reservation draft exists for session " + session.getUuid()));
	}
}
