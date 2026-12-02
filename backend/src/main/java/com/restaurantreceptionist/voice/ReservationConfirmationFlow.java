package com.restaurantreceptionist.voice;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.restaurantreceptionist.availability.AvailabilityService;
import com.restaurantreceptionist.availability.ArrivalWindows;
import com.restaurantreceptionist.availability.SameDateAlternativeResult;
import com.restaurantreceptionist.reservations.ConfirmedReservationCommand;
import com.restaurantreceptionist.reservations.DiningSession;
import com.restaurantreceptionist.reservations.ReservationCreationService;

/**
 * Final confirmation and same-date alternative flow of the telephone reservation (#37).
 *
 * <p>Every method runs inside the {@code /input} transaction, so creating the reservation, completing the session, deleting the draft, and publishing {@link TelephoneReservationConfirmed} commit or roll back together (RN-06).</p>
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class ReservationConfirmationFlow {
	private final VoiceReservationDraftRepository draftRepository;
	private final AvailabilityService availabilityService;
	private final ReservationCreationService reservationCreationService;
	private final VoiceCallSessionService voiceCallSessionService;
	private final GuidedCaptureFlow guidedCaptureFlow;
	private final ApplicationEventPublisher eventPublisher;

	public ReservationConfirmationFlow(VoiceReservationDraftRepository draftRepository,
									   AvailabilityService availabilityService, ReservationCreationService reservationCreationService,
									   VoiceCallSessionService voiceCallSessionService, GuidedCaptureFlow guidedCaptureFlow,
									   ApplicationEventPublisher eventPublisher) {
		this.draftRepository = draftRepository;
		this.availabilityService = availabilityService;
		this.reservationCreationService = reservationCreationService;
		this.voiceCallSessionService = voiceCallSessionService;
		this.guidedCaptureFlow = guidedCaptureFlow;
		this.eventPublisher = eventPublisher;
	}

	public CaptureResult startConfirmation(VoiceCallSession session) {
		VoiceReservationDraft draft = requireDraft(session);
		consumeCorrectionRound(draft);
		draft.clearAttemptsAndFailures();
		session.setCurrentStep(CurrentStep.FINAL_CONFIRMATION);
		return new CaptureResult.Prompt(readback(draft));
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
				case ACCEPT -> guidedCaptureFlow.resumeCapture(session, CapturePurpose.ALTERNATIVE_TIME);
				case DECLINE -> nextAlternative(session, draft, true);
				case REFUSE -> new CaptureResult.EndedWithoutReservation(ConfirmationFlowMessage.REFUSED.text());
				case NOT_UNDERSTOOD ->
					retryAfterCallerAttempt(draft, CallerInputRetryMessage.RETRY_CONFIRMATION, offer(draft));
			};
		};
	}

	private static void consumeCorrectionRound(VoiceReservationDraft draft) {
		if (draft.getCapturePurpose() == CapturePurpose.CORRECTION) {
			draft.setCorrectionRoundsUsed(draft.getCorrectionRoundsUsed() + 1);
			draft.setCapturePurpose(null);
		}
	}

	private CaptureResult nextAlternative(VoiceCallSession session, VoiceReservationDraft draft,
										  boolean otherServiceAlreadyOffered) {
		boolean otherServiceAvailable = !otherServiceAlreadyOffered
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
				draft.setAlternativeDatesUsed(draft.getAlternativeDatesUsed() + 1);
				yield prefixed(ConfirmationFlowMessage.ANOTHER_DATE.text(),
					guidedCaptureFlow.resumeCapture(session, CapturePurpose.ALTERNATIVE_DATE));
			}
			case END_CALL -> new CaptureResult.EndedWithoutReservation(ConfirmationFlowMessage.NO_ALTERNATIVE_LEFT.text());
		};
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
