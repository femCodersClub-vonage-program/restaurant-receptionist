package com.restaurantreceptionist.voice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import com.restaurantreceptionist.TestcontainersConfiguration;
import com.restaurantreceptionist.notifications.SmsEligibility;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class VoiceReservationDraftPersistenceIntegrationTests {

	@Autowired
	private Flyway flyway;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private VoiceCallSessionRepository voiceCallSessionRepository;

	@Autowired
	private VoiceReservationDraftRepository voiceReservationDraftRepository;

	@Test
	void appliesVoiceReservationDraftsMigration() {
		assertThat(flyway.info().applied())
			.extracting(migration -> migration.getVersion().getVersion())
			.contains("4");
		assertThat(jdbcTemplate.queryForObject(
			"SELECT to_regclass('public.voice_reservation_drafts') IS NOT NULL", Boolean.class)).isTrue();
	}

	@Test
	void acceptsEndedWithoutReservationState() {
		var uuid = UUID.randomUUID().toString();
		jdbcTemplate.update("""
			INSERT INTO voice_call_sessions (uuid, conversation_uuid, state, current_step)
			VALUES (?, ?, 'ENDED_WITHOUT_RESERVATION', NULL)
			""", uuid, UUID.randomUUID().toString());

		var retrieved = voiceCallSessionRepository.findByUuid(uuid).orElseThrow();

		assertThat(retrieved.getState()).isEqualTo(CallState.ENDED_WITHOUT_RESERVATION);
	}

	@Test
	void persistsAndRetrievesDraft() {
		var sessionId = newSessionId();
		var draft = VoiceReservationDraft.create(sessionId);
		draft.setFirstName("Inés");
		draft.setLastName("García");
		draft.setPhoneNumber("+34 600 000 000");
		draft.setSmsCapability(SmsEligibility.CAN_RECEIVE_SMS);
		draft.setReservationDate(LocalDate.parse("2027-05-14"));
		draft.setArrivalTime(LocalTime.parse("13:30"));
		draft.setPartySize((short) 4);
		draft.setCapturePurpose(CapturePurpose.CORRECTION);
		draft.setCorrectionRoundsUsed(1);
		draft.setAlternativeDatesUsed(2);
		draft.setStepAttempts(3);
		draft.setConsecutiveTechnicalFailures(4);

		var saved = voiceReservationDraftRepository.saveAndFlush(draft);
		var retrieved = voiceReservationDraftRepository.findById(saved.getId()).orElseThrow();

		assertThat(retrieved.getSessionId()).isEqualTo(sessionId);
		assertThat(retrieved.getFirstName()).isEqualTo("Inés");
		assertThat(retrieved.getLastName()).isEqualTo("García");
		assertThat(retrieved.getPhoneNumber()).isEqualTo("+34 600 000 000");
		assertThat(retrieved.getSmsCapability()).isEqualTo(SmsEligibility.CAN_RECEIVE_SMS);
		assertThat(retrieved.getReservationDate()).isEqualTo(LocalDate.parse("2027-05-14"));
		assertThat(retrieved.getArrivalTime()).isEqualTo(LocalTime.parse("13:30"));
		assertThat(retrieved.getPartySize()).isEqualTo((short) 4);
		assertThat(retrieved.getCapturePurpose()).isEqualTo(CapturePurpose.CORRECTION);
		assertThat(retrieved.getCorrectionRoundsUsed()).isEqualTo(1);
		assertThat(retrieved.getAlternativeDatesUsed()).isEqualTo(2);
		assertThat(retrieved.getStepAttempts()).isEqualTo(3);
		assertThat(retrieved.getConsecutiveTechnicalFailures()).isEqualTo(4);
		assertThat(retrieved.getCreatedAt()).isNotNull();
		assertThat(retrieved.getUpdatedAt()).isNotNull();
	}

	@Test
	void persistsMinimalDraftWithDefaultCounters() {
		var sessionId = newSessionId();
		jdbcTemplate.update("""
			INSERT INTO voice_reservation_drafts (session_id) VALUES (?)
			""", sessionId);

		var retrieved = voiceReservationDraftRepository.findBySessionId(sessionId).orElseThrow();

		assertThat(retrieved.getCorrectionRoundsUsed()).isZero();
		assertThat(retrieved.getAlternativeDatesUsed()).isZero();
		assertThat(retrieved.getStepAttempts()).isZero();
		assertThat(retrieved.getConsecutiveTechnicalFailures()).isZero();
	}

	@Test
	void rejectsDuplicateSessionId() {
		var sessionId = newSessionId();
		voiceReservationDraftRepository.saveAndFlush(VoiceReservationDraft.create(sessionId));

		assertThatThrownBy(() -> voiceReservationDraftRepository.saveAndFlush(VoiceReservationDraft.create(sessionId)))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void cascadeDeletesDraftWhenSessionDeleted() {
		var session = VoiceCallSession.create(UUID.randomUUID().toString(), UUID.randomUUID().toString());
		var savedSession = voiceCallSessionRepository.saveAndFlush(session);
		voiceReservationDraftRepository.saveAndFlush(VoiceReservationDraft.create(savedSession.getId()));

		voiceCallSessionRepository.delete(savedSession);
		voiceCallSessionRepository.flush();

		assertThat(voiceReservationDraftRepository.findBySessionId(savedSession.getId())).isEmpty();
	}

	@Test
	void rejectsUnsupportedSmsCapability() {
		var sessionId = newSessionId();

		assertThatThrownBy(() -> jdbcTemplate.update("""
			INSERT INTO voice_reservation_drafts (session_id, sms_capability) VALUES (?, 'YES')
			""", sessionId))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void rejectsUnsupportedCapturePurpose() {
		var sessionId = newSessionId();

		assertThatThrownBy(() -> jdbcTemplate.update("""
			INSERT INTO voice_reservation_drafts (session_id, capture_purpose) VALUES (?, 'OTHER')
			""", sessionId))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void rejectsPartySizeBelowMinimum() {
		var sessionId = newSessionId();

		assertThatThrownBy(() -> jdbcTemplate.update("""
			INSERT INTO voice_reservation_drafts (session_id, party_size) VALUES (?, 0)
			""", sessionId))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void rejectsPartySizeAboveMaximum() {
		var sessionId = newSessionId();

		assertThatThrownBy(() -> jdbcTemplate.update("""
			INSERT INTO voice_reservation_drafts (session_id, party_size) VALUES (?, 31)
			""", sessionId))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	private UUID newSessionId() {
		var session = VoiceCallSession.create(UUID.randomUUID().toString(), UUID.randomUUID().toString());
		return voiceCallSessionRepository.saveAndFlush(session).getId();
	}
}
