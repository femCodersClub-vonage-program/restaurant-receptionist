package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.restaurantreceptionist.config.VoiceProperties;

@ExtendWith(MockitoExtension.class)
class VoiceCaptureServiceTests {

	private static final String BASE_URL = "http://localhost:8080";

	@Mock
	private GuidedCaptureFlow guidedCaptureFlow;

	@Mock
	private VoiceCallSessionRepository sessionRepository;

	@Mock
	private VoiceCallSessionService voiceCallSessionService;

	@Mock
	private TurnTokenGenerator turnTokenGenerator;

	private NccoBuilder nccoBuilder;

	private VoiceCaptureService service;

	@BeforeEach
	void setUp() {
		nccoBuilder = new NccoBuilder(new VoiceProperties(Duration.ofMinutes(20), Duration.ofDays(30), 100, BASE_URL));
		service = new VoiceCaptureService(guidedCaptureFlow, sessionRepository, voiceCallSessionService, turnTokenGenerator, nccoBuilder);
	}

	@Test
	void beginOnNewSessionResumesInitialCaptureAndSetsTurnToken() {
		var session = VoiceCallSession.create("call-leg-uuid", null);
		when(sessionRepository.findByUuid("call-leg-uuid")).thenReturn(Optional.of(session));
		when(guidedCaptureFlow.resumeCapture(session, CapturePurpose.INITIAL))
			.thenReturn(new CaptureResult.Prompt("¿Para qué día?"));
		when(turnTokenGenerator.newToken()).thenReturn("token-1");

		List<NccoAction> ncco = service.begin("call-leg-uuid");

		assertThat(ncco).hasSize(3);
		assertThat(ncco.get(0)).isEqualTo(new NccoAction.Talk(
			"Le damos la bienvenida a Restaurant Receptionist. Este servicio le permite hacer una reserva por teléfono.", "es-ES"));
		assertThat(ncco.get(1)).isEqualTo(new NccoAction.Talk("¿Para qué día?", "es-ES"));
		assertThat(ncco.get(2)).isEqualTo(new NccoAction.Input(
			List.of("speech"),
			List.of(BASE_URL + "/api/webhooks/vonage/voice/input/token-1"),
			"POST",
			new Speech("es-ES", 10, 2.0, 60)));
		assertThat(session.getCurrentTurnId()).isEqualTo("token-1");
	}

	@Test
	void beginOnRepeatedAnswerReissuesCurrentStepWithoutReset() {
		var session = VoiceCallSession.create("call-leg-uuid", null);
		session.setCurrentStep(CurrentStep.RESERVATION_DATE);
		session.setCurrentTurnId("token-1");
		when(sessionRepository.findByUuid("call-leg-uuid")).thenReturn(Optional.of(session));

		List<NccoAction> ncco = service.begin("call-leg-uuid");

		assertThat(ncco.get(0)).isEqualTo(new NccoAction.Talk(CurrentStep.RESERVATION_DATE.getPrompt(), "es-ES"));
		assertThat(session.getCurrentTurnId()).isEqualTo("token-1");
		verify(guidedCaptureFlow, never()).resumeCapture(any(), any());
	}

	@Test
	void handleInputMatchingTokenAdvancesStepAndSetsNewTurnToken() {
		var session = VoiceCallSession.create("call-leg-uuid", null);
		session.setCurrentStep(CurrentStep.RESERVATION_DATE);
		session.setCurrentTurnId("token-1");
		when(sessionRepository.findByUuid("call-leg-uuid")).thenReturn(Optional.of(session));
		when(guidedCaptureFlow.captureField(session, new CallerInput.Speech("mañana")))
			.thenReturn(new CaptureResult.Prompt("¿A qué hora?"));
		when(turnTokenGenerator.newToken()).thenReturn("token-2");

		List<NccoAction> ncco = service.handleInput("call-leg-uuid", "token-1", new CallerInput.Speech("mañana"));

		assertThat(ncco.get(0)).isEqualTo(new NccoAction.Talk("¿A qué hora?", "es-ES"));
		assertThat(session.getCurrentTurnId()).isEqualTo("token-2");
	}

	@Test
	void handleInputStaleTokenReissuesWithoutProcessing() {
		var session = VoiceCallSession.create("call-leg-uuid", null);
		session.setCurrentStep(CurrentStep.RESERVATION_DATE);
		session.setCurrentTurnId("token-1");
		when(sessionRepository.findByUuid("call-leg-uuid")).thenReturn(Optional.of(session));

		List<NccoAction> ncco = service.handleInput("call-leg-uuid", "stale", new CallerInput.Speech("mañana"));

		assertThat(ncco.get(0)).isEqualTo(new NccoAction.Talk(CurrentStep.RESERVATION_DATE.getPrompt(), "es-ES"));
		assertThat(session.getCurrentTurnId()).isEqualTo("token-1");
		verify(guidedCaptureFlow, never()).captureField(any(), any());
	}

	@Test
	void handleInputEndedWithoutReservationEndsCallAndDeletesDraft() {
		var session = VoiceCallSession.create("call-leg-uuid", null);
		session.setCurrentStep(CurrentStep.RESERVATION_DATE);
		session.setCurrentTurnId("token-1");
		when(sessionRepository.findByUuid("call-leg-uuid")).thenReturn(Optional.of(session));
		when(guidedCaptureFlow.captureField(session, new CallerInput.Speech("mañana")))
			.thenReturn(new CaptureResult.EndedWithoutReservation("adiós"));

		List<NccoAction> ncco = service.handleInput("call-leg-uuid", "token-1", new CallerInput.Speech("mañana"));

		assertThat(ncco.get(0)).isEqualTo(new NccoAction.Talk("adiós", "es-ES"));
		verify(voiceCallSessionService).endWithoutReservation(session);
	}

	@Test
	void handleInputUnknownOrEndedSessionReturnsTerminalNcco() {
		when(sessionRepository.findByUuid("call-leg-uuid")).thenReturn(Optional.empty());

		List<NccoAction> ncco = service.handleInput("call-leg-uuid", "token-1", new CallerInput.Speech("mañana"));

		assertThat(ncco).hasSize(1);
		assertThat(ncco.get(0)).isInstanceOf(NccoAction.Talk.class);
		verify(guidedCaptureFlow, never()).captureField(any(), any());
	}
}
