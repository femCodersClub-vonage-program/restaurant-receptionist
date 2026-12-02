package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.restaurantreceptionist.TestcontainersConfiguration;
import com.restaurantreceptionist.notifications.ReservationNotificationRequestService;
import com.restaurantreceptionist.notifications.SmsEligibility;
import com.restaurantreceptionist.reservations.ConfirmedReservationCommand;
import com.restaurantreceptionist.reservations.ReservationCreationResult;
import com.restaurantreceptionist.reservations.ReservationCreationService;
import com.restaurantreceptionist.webhooks.VonageWebhookFixtures;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
	"vonage.webhooks.enabled=true",
	"vonage.webhooks.api-key=" + VonageWebhookFixtures.API_KEY,
	"vonage.webhooks.signature-secret=" + VonageWebhookFixtures.SIGNATURE_SECRET,
	"vonage.webhooks.application-id=" + VonageWebhookFixtures.APPLICATION_ID })
@AutoConfigureMockMvc
class VoiceReservationInputIntegrationTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private Clock clock;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private VoiceCallSessionRepository sessionRepository;

	@Autowired
	private VoiceReservationDraftRepository draftRepository;

	@Autowired
	private ReservationCreationService reservationCreationService;

	@MockitoBean
	private ReservationNotificationRequestService notificationRequestService;

	private String callUuid;

	private LocalDate reservationDate;

	@BeforeEach
	void setUp() {
		callUuid = UUID.randomUUID().toString();
		reservationDate = LocalDate.now(clock).plusDays(500 + Math.floorMod(callUuid.hashCode(), 100_000));
	}

	@AfterEach
	void cleanUp() {
		jdbcTemplate.update("DELETE FROM voice_call_sessions WHERE uuid = ?", callUuid);
		jdbcTemplate.update("DELETE FROM reservations WHERE reservation_date = ?", reservationDate);
	}

	@Test
	void confirmedInputCommitsOneReservationDeletesDraftAndDoesNotRepeatTheEvent() throws Exception {
		startCall();
		captureCompleteReservation("14:00", "2");
		String confirmationTurn = currentTurn();

		input("sí").andExpect(status().isOk())
			.andExpect(jsonPath("$[0].text").value(ConfirmationFlowMessage.CONFIRMED.text()));

		var session = sessionRepository.findByUuid(callUuid).orElseThrow();
		assertThat(session.getState()).isEqualTo(CallState.COMPLETED);
		assertThat(session.getReservationId()).isNotNull();
		assertThat(draftRepository.findBySessionId(session.getId())).isEmpty();
		assertThat(reservationCount()).isEqualTo(1);
		verify(notificationRequestService).request(session.getReservationId(), SmsEligibility.CAN_RECEIVE_SMS);

		inputAtTurn(confirmationTurn, "sí").andExpect(status().isOk())
			.andExpect(jsonPath("$[0].text").value(ConfirmationFlowMessage.CONFIRMED.text()));
		assertThat(reservationCount()).isEqualTo(1);
		verify(notificationRequestService, times(1)).request(session.getReservationId(), SmsEligibility.CAN_RECEIVE_SMS);

		send("/api/webhooks/vonage/voice/event", "{\"uuid\":\"" + callUuid + "\",\"status\":\"completed\"}")
			.andExpect(status().isNoContent());
		assertThat(sessionRepository.findByUuid(callUuid).orElseThrow().getState()).isEqualTo(CallState.COMPLETED);
	}

	@Test
	void hangupBeforeConfirmationCannotCreateAReservation() throws Exception {
		startCall();
		captureCompleteReservation("14:00", "2");
		var session = sessionRepository.findByUuid(callUuid).orElseThrow();

		send("/api/webhooks/vonage/voice/event", "{\"uuid\":\"" + callUuid + "\",\"status\":\"completed\"}")
			.andExpect(status().isNoContent());
		assertThat(draftRepository.findBySessionId(session.getId())).isEmpty();

		input("sí").andExpect(status().isOk());
		assertThat(sessionRepository.findByUuid(callUuid).orElseThrow().getState()).isEqualTo(CallState.ABANDONED);
		assertThat(reservationCount()).isZero();
		verifyNoInteractions(notificationRequestService);
	}

	@Test
	void refusalLeavesNoDraftOrReservation() throws Exception {
		startCall();
		captureCompleteReservation("14:00", "2");
		var session = sessionRepository.findByUuid(callUuid).orElseThrow();

		input("no quiero reservar").andExpect(status().isOk());
		assertThat(sessionRepository.findByUuid(callUuid).orElseThrow().getState())
			.isEqualTo(CallState.ENDED_WITHOUT_RESERVATION);
		assertThat(draftRepository.findBySessionId(session.getId())).isEmpty();
		assertThat(reservationCount()).isZero();
		verifyNoInteractions(notificationRequestService);
	}

	@Test
	void threeSilentConfirmationAttemptsEndWithoutReservation() throws Exception {
		startCall();
		captureCompleteReservation("14:00", "2");
		var session = sessionRepository.findByUuid(callUuid).orElseThrow();

		inputWithNoSpeech().andExpect(status().isOk());
		inputWithNoSpeech().andExpect(status().isOk());
		inputWithNoSpeech().andExpect(status().isOk());

		assertThat(sessionRepository.findByUuid(callUuid).orElseThrow().getState())
			.isEqualTo(CallState.ENDED_WITHOUT_RESERVATION);
		assertThat(draftRepository.findBySessionId(session.getId())).isEmpty();
		assertThat(reservationCount()).isZero();
		verifyNoInteractions(notificationRequestService);
	}

	@Test
	void concurrentDuplicateConfirmationsCannotCreateTwoReservations() throws Exception {
		startCall();
		captureCompleteReservation("14:00", "2");
		String confirmationTurn = currentTurn();
		var start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var first = executor.submit(() -> {
				start.await();
				return inputAtTurn(confirmationTurn, "sí").andReturn().getResponse().getStatus();
			});
			var second = executor.submit(() -> {
				start.await();
				return inputAtTurn(confirmationTurn, "sí").andReturn().getResponse().getStatus();
			});
			start.countDown();
			assertThat(first.get(30, TimeUnit.SECONDS)).isIn(200, 503);
			assertThat(second.get(30, TimeUnit.SECONDS)).isIn(200, 503);
		}

		var session = sessionRepository.findByUuid(callUuid).orElseThrow();
		assertThat(session.getState()).isEqualTo(CallState.COMPLETED);
		assertThat(reservationCount()).isEqualTo(1);
		assertThat(draftRepository.findBySessionId(session.getId())).isEmpty();
		verify(notificationRequestService, times(1)).request(session.getReservationId(), SmsEligibility.CAN_RECEIVE_SMS);
	}

	@Test
	void concurrentHangupAndConfirmationLeaveOneConsistentTerminalOutcome() throws Exception {
		startCall();
		captureCompleteReservation("14:00", "2");
		String confirmationTurn = currentTurn();
		String hangupBody = "{\"uuid\":\"" + callUuid + "\",\"status\":\"completed\"}";
		var start = new CountDownLatch(1);
		int confirmationStatus;
		int hangupStatus;
		try (var executor = Executors.newFixedThreadPool(2)) {
			var confirmation = executor.submit(() -> {
				start.await();
				return inputAtTurn(confirmationTurn, "sí").andReturn().getResponse().getStatus();
			});
			var hangup = executor.submit(() -> {
				start.await();
				return send("/api/webhooks/vonage/voice/event", hangupBody)
					.andReturn().getResponse().getStatus();
			});
			start.countDown();
			confirmationStatus = confirmation.get(30, TimeUnit.SECONDS);
			hangupStatus = hangup.get(30, TimeUnit.SECONDS);
		}
		assertThat(confirmationStatus).isIn(200, 503);
		assertThat(hangupStatus).isIn(204, 503);
		if (confirmationStatus == 503) {
			inputAtTurn(confirmationTurn, "sí").andExpect(status().isOk());
		}
		if (hangupStatus == 503) {
			send("/api/webhooks/vonage/voice/event", hangupBody).andExpect(status().isNoContent());
		}

		var session = sessionRepository.findByUuid(callUuid).orElseThrow();
		assertThat(draftRepository.findBySessionId(session.getId())).isEmpty();
		if (session.getState() == CallState.COMPLETED) {
			assertThat(reservationCount()).isEqualTo(1);
			verify(notificationRequestService, times(1))
				.request(session.getReservationId(), SmsEligibility.CAN_RECEIVE_SMS);
		} else {
			assertThat(session.getState()).isEqualTo(CallState.ABANDONED);
			assertThat(reservationCount()).isZero();
			verifyNoInteractions(notificationRequestService);
		}
	}

	@Test
	void acceptedDinnerAlternativeKeepsThePartySizeAndCanBeConfirmed() throws Exception {
		var seeded = reservationCreationService.create(new ConfirmedReservationCommand(
			"Fictional", "Party", "+34600000000", reservationDate, java.time.LocalTime.of(14, 0), 30));
		assertThat(seeded).isInstanceOf(ReservationCreationResult.Created.class);
		startCall();
		input(reservationDate.toString());
		input("14:00");
		input("2");
		assertThat(sessionRepository.findByUuid(callUuid).orElseThrow().getCurrentStep())
			.isEqualTo(CurrentStep.OFFERING_SAME_DATE_SERVICE);

		input("sí");
		assertThat(sessionRepository.findByUuid(callUuid).orElseThrow().getCurrentStep())
			.isEqualTo(CurrentStep.ARRIVAL_TIME);
		input("14:30");
		var pendingAlternative = sessionRepository.findByUuid(callUuid).orElseThrow();
		assertThat(pendingAlternative.getCurrentStep()).isEqualTo(CurrentStep.ARRIVAL_TIME);
		assertThat(draftRepository.findBySessionId(pendingAlternative.getId()).orElseThrow().getArrivalTime())
			.isEqualTo(java.time.LocalTime.of(14, 0));
		input("21:00");
		assertThat(sessionRepository.findByUuid(callUuid).orElseThrow().getCurrentStep())
			.isEqualTo(CurrentStep.FIRST_NAME);
		captureIdentityAndSms();
		input("sí").andExpect(status().isOk())
			.andExpect(jsonPath("$[0].text").value(ConfirmationFlowMessage.CONFIRMED.text()));

		assertThat(jdbcTemplate.queryForObject(
			"SELECT COUNT(*) FROM reservations WHERE reservation_date = ? AND service = 'DINNER'",
			Integer.class, reservationDate)).isEqualTo(1);
		assertThat(reservationCount()).isEqualTo(2);
	}

	private void startCall() throws Exception {
		send("/api/webhooks/vonage/voice/answer", "{\"uuid\":\"" + callUuid + "\"}")
			.andExpect(status().isOk());
	}

	private void captureCompleteReservation(String arrivalTime, String partySize) throws Exception {
		input(reservationDate.toString());
		input(arrivalTime);
		input(partySize);
		captureIdentityAndSms();
	}

	private void captureIdentityAndSms() throws Exception {
		input("Fictional");
		input("Guest");
		input("600000000");
		input("sí");
		assertThat(sessionRepository.findByUuid(callUuid).orElseThrow().getCurrentStep())
			.isEqualTo(CurrentStep.FINAL_CONFIRMATION);
	}

	private ResultActions input(String text) throws Exception {
		return inputAtTurn(currentTurn(), text);
	}

	private ResultActions inputWithNoSpeech() throws Exception {
		String body = "{\"uuid\":\"" + callUuid
			+ "\",\"speech\":{\"results\":[],\"timeout_reason\":\"start_timeout\"}}";
		return send("/api/webhooks/vonage/voice/input/" + currentTurn(), body);
	}

	private ResultActions inputAtTurn(String turnId, String text) throws Exception {
		String body = "{\"uuid\":\"" + callUuid + "\",\"speech\":{\"results\":[{\"text\":\"" + text
			+ "\",\"confidence\":0.9}]}}";
		return send("/api/webhooks/vonage/voice/input/" + turnId, body);
	}

	private String currentTurn() {
		return sessionRepository.findByUuid(callUuid).orElseThrow().getCurrentTurnId();
	}

	private int reservationCount() {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM reservations WHERE reservation_date = ?",
			Integer.class, reservationDate);
	}

	private ResultActions send(String url, String body) throws Exception {
		return mockMvc.perform(post(url)
			.header(HttpHeaders.AUTHORIZATION, VonageWebhookFixtures.authorizationFor(body))
			.contentType(MediaType.APPLICATION_JSON)
			.content(body));
	}
}
