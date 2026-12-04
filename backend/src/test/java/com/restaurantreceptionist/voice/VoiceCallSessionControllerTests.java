package com.restaurantreceptionist.voice;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.restaurantreceptionist.webhooks.WebhookSignatureVerification;
import com.restaurantreceptionist.webhooks.WebhookSignatureVerifier;

@WebMvcTest(VoiceCallSessionController.class)
class VoiceCallSessionControllerTests {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private WebhookSignatureVerifier signatureVerifier;

	@MockitoBean
	private VoiceCallSessionService voiceCallSessionService;

	@MockitoBean
	private VoiceCaptureService voiceCaptureService;

	@BeforeEach
	void verifiedByDefault() {
		when(signatureVerifier.verify(any(), any())).thenReturn(WebhookSignatureVerification.VERIFIED);
	}

	@Test
	void answerRejectsMissingSignatureWithServiceUnavailable() throws Exception {
		when(signatureVerifier.verify(any(), any())).thenReturn(WebhookSignatureVerification.MISSING_SIGNATURE);

		mockMvc.perform(post("/api/webhooks/vonage/voice/answer")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"uuid\":\"call-leg-uuid\"}"))
			.andExpect(status().isServiceUnavailable());

		verifyNoInteractions(voiceCallSessionService);
	}

	@Test
	void eventRejectsInvalidSignatureWithUnauthorized() throws Exception {
		when(signatureVerifier.verify(any(), any())).thenReturn(WebhookSignatureVerification.INVALID_SIGNATURE);

		mockMvc.perform(post("/api/webhooks/vonage/voice/event")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"uuid\":\"call-leg-uuid\",\"status\":\"answered\"}"))
			.andExpect(status().isUnauthorized());

		verifyNoInteractions(voiceCallSessionService);
	}

	@Test
	void answerRejectsMissingUuidWithBadRequestWhenVerified() throws Exception {
		mockMvc.perform(post("/api/webhooks/vonage/voice/answer")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.field").value("uuid"));

		verifyNoInteractions(voiceCallSessionService);
	}

	@Test
	void answerReturnsFirstQuestionNccoWhenVerified() throws Exception {
		when(voiceCallSessionService.answer("call-leg-uuid", null))
			.thenReturn(new AnswerResult.Opened(VoiceCallSession.create("call-leg-uuid", null)));
		when(voiceCaptureService.begin("call-leg-uuid"))
			.thenReturn(List.of(new NccoAction.Talk("Hola", "es-ES")));

		mockMvc.perform(post("/api/webhooks/vonage/voice/answer")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"uuid\":\"call-leg-uuid\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].action").value("talk"));
	}

	@Test
	void eventAcknowledgesWhenVerified() throws Exception {
		when(voiceCallSessionService.handleEvent(any())).thenReturn(new CallEventResult.Acknowledged());

		mockMvc.perform(post("/api/webhooks/vonage/voice/event")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"uuid\":\"call-leg-uuid\",\"status\":\"answered\"}"))
			.andExpect(status().isNoContent());
	}

	@Test
	void answerReturnsInternalServerErrorWhenSessionCannotBeLocated() throws Exception {
		when(voiceCallSessionService.answer("call-leg-uuid", null))
			.thenThrow(new VoiceCallSessionNotFoundException("call-leg-uuid"));

		mockMvc.perform(post("/api/webhooks/vonage/voice/answer")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"uuid\":\"call-leg-uuid\"}"))
			.andExpect(status().isInternalServerError());
	}

	@Test
	void answerReturnsServiceUnavailableOnPersistenceFailure() throws Exception {
		when(voiceCallSessionService.answer("call-leg-uuid", null))
			.thenThrow(new DataAccessResourceFailureException("simulated persistence failure"));

		mockMvc.perform(post("/api/webhooks/vonage/voice/answer")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"uuid\":\"call-leg-uuid\"}"))
			.andExpect(status().isServiceUnavailable());
	}

	@Test
	void answerRejectsUnreadableBodyWithBadRequest() throws Exception {
		mockMvc.perform(post("/api/webhooks/vonage/voice/answer")
				.contentType(MediaType.APPLICATION_JSON)
				.content("not json"))
			.andExpect(status().isBadRequest());

		verifyNoInteractions(voiceCallSessionService);
	}

	@Test
	void inputRejectsMissingSignatureWithServiceUnavailable() throws Exception {
		when(signatureVerifier.verify(any(), any())).thenReturn(WebhookSignatureVerification.MISSING_SIGNATURE);

		mockMvc.perform(post("/api/webhooks/vonage/voice/input/turn-1")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"uuid\":\"call-leg-uuid\",\"speech\":{\"results\":[{\"text\":\"mañana\",\"confidence\":0.9}]}}"))
			.andExpect(status().isServiceUnavailable());

		verifyNoInteractions(voiceCaptureService);
	}

	@Test
	void inputMissingUuidReturnsTerminalNcco() throws Exception {
		when(voiceCaptureService.missingUuidNcco(null, null)).thenReturn(List.of(new NccoAction.Talk("adiós", "es-ES")));

		mockMvc.perform(post("/api/webhooks/vonage/voice/input/turn-1")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"speech\":{\"results\":[{\"text\":\"mañana\",\"confidence\":0.9}]}}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].action").value("talk"));
	}

	@Test
	void inputDelegatesParsedSpeechToCaptureService() throws Exception {
		when(voiceCaptureService.handleInput("call-leg-uuid", "turn-1", new CallerInput.Speech("mañana")))
			.thenReturn(List.of(new NccoAction.Talk("¿A qué hora?", "es-ES")));

		mockMvc.perform(post("/api/webhooks/vonage/voice/input/turn-1")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"uuid\":\"call-leg-uuid\",\"speech\":{\"results\":[{\"text\":\"mañana\",\"confidence\":0.9}]}}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].action").value("talk"));
	}

	@Test
	void inputRejectsUnreadableBodyWithBadRequest() throws Exception {
		mockMvc.perform(post("/api/webhooks/vonage/voice/input/turn-1")
				.contentType(MediaType.APPLICATION_JSON)
				.content("not json"))
			.andExpect(status().isBadRequest());

		verifyNoInteractions(voiceCaptureService);
	}
}
