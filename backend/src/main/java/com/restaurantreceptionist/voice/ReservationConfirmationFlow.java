package com.restaurantreceptionist.voice;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.restaurantreceptionist.availability.AvailabilityService;
import com.restaurantreceptionist.reservations.ConfirmedReservationCommand;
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

	private static void consumeCorrectionRound(VoiceReservationDraft draft) {
		if (draft.getCapturePurpose() == CapturePurpose.CORRECTION) {
			draft.setCorrectionRoundsUsed(draft.getCorrectionRoundsUsed() + 1);
			draft.setCapturePurpose(null);
		}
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
