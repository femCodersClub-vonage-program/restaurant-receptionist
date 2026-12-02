package com.restaurantreceptionist.voice;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VoiceCaptureService {

	private static final Logger log = LoggerFactory.getLogger(VoiceCaptureService.class);

	private static final String TERMINAL_MESSAGE =
		"Lo sentimos, no hemos podido procesar su solicitud. Por favor, vuelva a llamar.";

	private final GuidedCaptureFlow guidedCaptureFlow;
	private final ReservationConfirmationFlow confirmationFlow;
	private final VoiceCallSessionRepository sessionRepository;
	private final VoiceCallSessionService voiceCallSessionService;
	private final TurnTokenGenerator turnTokenGenerator;
	private final NccoBuilder nccoBuilder;

	public VoiceCaptureService(GuidedCaptureFlow guidedCaptureFlow, ReservationConfirmationFlow confirmationFlow, VoiceCallSessionRepository sessionRepository, VoiceCallSessionService voiceCallSessionService, TurnTokenGenerator turnTokenGenerator, NccoBuilder nccoBuilder) {
		this.guidedCaptureFlow = guidedCaptureFlow;
		this.confirmationFlow = confirmationFlow;
		this.sessionRepository = sessionRepository;
		this.voiceCallSessionService = voiceCallSessionService;
		this.turnTokenGenerator = turnTokenGenerator;
		this.nccoBuilder = nccoBuilder;
	}

	@Transactional
	public List<NccoAction> begin(String uuid) {
		VoiceCallSession session = sessionRepository.findByUuid(uuid)
			.orElseThrow(() -> new VoiceCallSessionNotFoundException(uuid));

		if (!session.isActive()) {
			return terminalNcco();
		}
		if (session.getCurrentStep() == CurrentStep.INITIAL_GREETING) {
			List<NccoAction> prompt = emit(session, guidedCaptureFlow.resumeCapture(session, CapturePurpose.INITIAL));
			return withGreeting(prompt);
		}
		return nccoBuilder.prompt(currentPrompt(session), session.getCurrentTurnId());
	}

	private List<NccoAction> withGreeting(List<NccoAction> prompt) {
		List<NccoAction> ncco = new ArrayList<>(prompt.size() + 1);
		ncco.add(nccoBuilder.greeting());
		ncco.addAll(prompt);
		return ncco;
	}

	@Transactional
	public List<NccoAction> handleInput(String uuid, String turnId, CallerInput input) {
		VoiceCallSession session = sessionRepository.findByUuid(uuid).orElse(null);
		if (session != null && session.getState() == CallState.COMPLETED) {
			log.info("Voice input after the reservation was confirmed; repeating the confirmation (category=REPLAY, uuid={})",
				session.getUuid());
			return nccoBuilder.terminal(ConfirmationFlowMessage.CONFIRMED.text());
		}
		if (session == null || !session.isActive()) {
			return terminalNcco();
		}
		if (!Objects.equals(turnId, session.getCurrentTurnId())) {
			log.info("Voice input for stale turn token ignored; re-issuing current prompt (category=REPLAY, uuid={}, turnId={})",
				session.getUuid(), turnId);
			return nccoBuilder.prompt(currentPrompt(session), session.getCurrentTurnId());
		}
		return emit(session, dispatch(session, input));
	}

	public List<NccoAction> terminalNcco() {
		return nccoBuilder.terminal(TERMINAL_MESSAGE);
	}

	public List<NccoAction> missingUuidNcco(String conversationUuid, String timestamp) {
		log.warn("Voice input without uuid not processed; returning terminal NCCO (category=MISSING_UUID, conversationUuid={}, timestamp={})",
			conversationUuid, timestamp);
		return terminalNcco();
	}

	private List<NccoAction> emit(VoiceCallSession session, CaptureResult result) {
		return switch (result) {
			case CaptureResult.Prompt(String text) -> {
				String token = turnTokenGenerator.newToken();
				session.setCurrentTurnId(token);
				yield nccoBuilder.prompt(text, token);
			}
			case CaptureResult.EndedWithoutReservation(String text) -> {
				voiceCallSessionService.endWithoutReservation(session);
				yield nccoBuilder.terminal(text);
			}
			case CaptureResult.Completed(String text) -> nccoBuilder.terminal(text);
			case CaptureResult.SummaryReady ignored -> emit(session, confirmationFlow.startConfirmation(session));
			case CaptureResult.CapacityShortage ignored -> emit(session, confirmationFlow.startAlternative(session));
		};
	}

	private CaptureResult dispatch(VoiceCallSession session, CallerInput input) {
		if (!ownedByConfirmationFlow(session.getCurrentStep())) {
			return guidedCaptureFlow.captureField(session, input);
		}
		return switch (session.getCurrentStep()) {
			case OFFERING_SAME_DATE_SERVICE -> confirmationFlow.handleAlternative(session, input);
			case CORRECTION_FIELD -> confirmationFlow.handleCorrectionField(session, input);
			default -> confirmationFlow.handleConfirmation(session, input);
		};
	}

	private String currentPrompt(VoiceCallSession session) {
		return ownedByConfirmationFlow(session.getCurrentStep())
			? confirmationFlow.currentPrompt(session)
			: session.getCurrentStepPrompt();
	}

	private static boolean ownedByConfirmationFlow(CurrentStep step) {
		return switch (step) {
			case FINAL_CONFIRMATION, OFFERING_SAME_DATE_SERVICE, CORRECTION_FIELD -> true;
			case INITIAL_GREETING, RESERVATION_DATE, ARRIVAL_TIME, PARTY_SIZE, FIRST_NAME, LAST_NAME, PHONE_NUMBER, SMS_CAPABILITY -> false;
		};
	}
}
