package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.restaurantreceptionist.TestcontainersConfiguration;
import com.restaurantreceptionist.reservations.ConfirmedReservationCommand;
import com.restaurantreceptionist.reservations.ReservationCreationResult.Created;
import com.restaurantreceptionist.reservations.ReservationCreationService;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class VoiceCallSessionCompletionIntegrationTests {

	private static final LocalTime LUNCH_TIME = LocalTime.of(14, 0);

	@Autowired
	private VoiceCallSessionService voiceCallSessionService;

	@Autowired
	private VoiceCallSessionRepository voiceCallSessionRepository;

	@Autowired
	private ReservationCreationService reservationCreationService;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private Clock clock;

	private LocalDate reservationDate;

	private String callUuid;

	@BeforeEach
	void setUp() {
		reservationDate = LocalDate.now(clock).plusDays(45);
		callUuid = UUID.randomUUID().toString();
		cleanUp();
	}

	@AfterEach
	void tearDown() {
		cleanUp();
	}

	@Test
	void completeWithReservationRequiresAnActiveTransaction() {
		var session = voiceCallSessionRepository.saveAndFlush(VoiceCallSession.create(callUuid, null));

		assertThatThrownBy(() -> voiceCallSessionService.completeWithReservation(session, UUID.randomUUID()))
			.isInstanceOf(IllegalTransactionStateException.class);

		assertThat(storedSession().getState()).isEqualTo(CallState.ACTIVE);
	}

	@Test
	void reservationAndCompletedSessionCommitTogether() {
		voiceCallSessionRepository.saveAndFlush(VoiceCallSession.create(callUuid, null));

		UUID reservationId = new TransactionTemplate(transactionManager).execute(status -> {
			var created = (Created) reservationCreationService.create(command());
			var session = voiceCallSessionRepository.findByUuid(callUuid).orElseThrow();

			voiceCallSessionService.completeWithReservation(session, created.reservationId());
			return created.reservationId();
		});

		var stored = storedSession();

		assertThat(stored.getState()).isEqualTo(CallState.COMPLETED);

		assertThat(stored.getReservationId()).isEqualTo(reservationId);
		assertThat(reservationsOnTestDate()).isEqualTo(1);
	}

	@Test
	void reservationIsRolledBackWhenSessionIsNoLongerActive() {
		var abandoned = VoiceCallSession.create(callUuid, null);

		abandoned.markAbandoned(EndReason.DECLINED, DisconnectedBy.CALLER, Instant.now(clock));
		voiceCallSessionRepository.saveAndFlush(abandoned);

		assertThatThrownBy(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
			var created = (Created) reservationCreationService.create(command());
			var session = voiceCallSessionRepository.findByUuid(callUuid).orElseThrow();

			voiceCallSessionService.completeWithReservation(session, created.reservationId());
		})).isInstanceOf(VoiceCallSessionNotActiveException.class);

		assertThat(reservationsOnTestDate()).isZero();

		assertThat(storedSession().getState()).isEqualTo(CallState.ABANDONED);

		assertThat(storedSession().getReservationId()).isNull();
	}

	@Test
	void databaseRejectsCompletedSessionWithoutReservation() {
		voiceCallSessionRepository.saveAndFlush(VoiceCallSession.create(callUuid, null));

		assertThatThrownBy(() -> jdbcTemplate.update(
			"UPDATE voice_call_sessions SET state = 'COMPLETED' WHERE uuid = ?", callUuid))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	private VoiceCallSession storedSession() {
		return voiceCallSessionRepository.findByUuid(callUuid).orElseThrow();
	}

	private int reservationsOnTestDate() {
		return jdbcTemplate.queryForObject(
			"SELECT COUNT(*) FROM reservations WHERE reservation_date = ?", Integer.class, reservationDate);
	}

	private ConfirmedReservationCommand command() {
		return new ConfirmedReservationCommand("Fictional", "Guest", "+34600000000", reservationDate, LUNCH_TIME, 2);
	}

	private void cleanUp() {
		jdbcTemplate.update("DELETE FROM voice_call_sessions WHERE uuid = ?", callUuid);
		jdbcTemplate.update("DELETE FROM reservations WHERE reservation_date = ?", reservationDate);
	}
}
