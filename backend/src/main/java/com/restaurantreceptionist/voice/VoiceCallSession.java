package com.restaurantreceptionist.voice;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "voice_call_sessions")
@EntityListeners(AuditingEntityListener.class)
public class VoiceCallSession {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@JdbcTypeCode(SqlTypes.UUID)
	private UUID id;

	@Column(name = "uuid", unique = true, nullable = false)
	private String uuid;

	@Column(name = "conversation_uuid")
	private String conversationUuid;

	@Enumerated(EnumType.STRING)
	@Column(name = "state", nullable = false, length = 25)
	private CallState state;

	@Enumerated(EnumType.STRING)
	@Column(name = "current_step", length = 64)
	private CurrentStep currentStep;

	@Column(name = "current_turn_id")
	private String currentTurnId;

	@CreatedDate
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@LastModifiedDate
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Column(name = "terminal_at")
	private Instant terminalAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "end_reason")
	private EndReason endReason;

	@Enumerated(EnumType.STRING)
	@Column(name = "disconnected_by", length = 20)
	private DisconnectedBy disconnectedBy;

	@JdbcTypeCode(SqlTypes.UUID)
	@Column(name = "reservation_id", unique = true)
	private UUID reservationId;

	@Version
	private Long version;

	protected VoiceCallSession() {
	}

	public VoiceCallSession(String uuid, String conversationUuid, CallState state, CurrentStep currentStep, EndReason endReason, DisconnectedBy disconnectedBy, Instant terminalAt) {
		Objects.requireNonNull(uuid, "uuid must not be null");
		this.uuid = uuid;
		this.conversationUuid = conversationUuid;
		this.state = state;
		this.currentStep = currentStep;
		this.endReason = endReason;
		this.disconnectedBy = disconnectedBy;
		this.terminalAt = terminalAt;
	}

	public static VoiceCallSession create(String uuid, String conversationUuid){
		return new VoiceCallSession(uuid, conversationUuid, CallState.ACTIVE, CurrentStep.INITIAL_GREETING, null, null, null);
	}

	public static VoiceCallSession createAsAbandoned(String uuid, String conversationUuid, EndReason endReason, DisconnectedBy disconnectedBy, Instant terminalAt) {
		Objects.requireNonNull(terminalAt, "now must not be null");
		return new VoiceCallSession(uuid, conversationUuid, CallState.ABANDONED, null, endReason, disconnectedBy, terminalAt);
	}

	public boolean markAbandoned(EndReason endReason, DisconnectedBy disconnectedBy, Instant now) {
		Objects.requireNonNull(now, "now must not be null");
		if (state != CallState.ACTIVE) {
			return false;
		}
		this.state = CallState.ABANDONED;
		this.endReason = endReason;
		this.disconnectedBy = disconnectedBy;
		this.terminalAt = now;
		return true;
	}

	public boolean markExpired(Instant now) {
		Objects.requireNonNull(now, "now must not be null");
		if (state != CallState.ACTIVE) {
			return false;
		}
		this.state = CallState.EXPIRED;
		this.terminalAt = now;
		return true;
	}

	public boolean markEndedWithoutReservation(Instant now) {
		Objects.requireNonNull(now, "now must not be null");
		if (state != CallState.ACTIVE) {
			return false;
		}
		this.state = CallState.ENDED_WITHOUT_RESERVATION;
		this.terminalAt = now;
		return true;
	}

	public boolean markCompleted(UUID reservationId, Instant now) {
		Objects.requireNonNull(reservationId, "reservationId must not be null");
		Objects.requireNonNull(now, "now must not be null");
		if (state != CallState.ACTIVE) {
			return false;
		}
		this.state = CallState.COMPLETED;
		this.reservationId = reservationId;
		this.terminalAt = now;
		return true;
	}

	public boolean isActive() {
		return this.state == CallState.ACTIVE;
	}

	public UUID getId() {
		return id;
	}

	public String getUuid() {
		return uuid;
	}

	public String getConversationUuid() {
		return conversationUuid;
	}

	public CallState getState() {
		return state;
	}

	public CurrentStep getCurrentStep() {
		return currentStep;
	}

	public String getCurrentStepPrompt(){
		return currentStep.getPrompt();
	}

	public void setCurrentStep(CurrentStep currentStep) {
		this.currentStep = currentStep;
	}

	public String getCurrentTurnId() {
		return currentTurnId;
	}

	public void setCurrentTurnId(String currentTurnId) {
		this.currentTurnId = currentTurnId;
	}

	public String getCurrentStepName() {
		return currentStep.name();
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	public Instant getTerminalAt() {
		return terminalAt;
	}

	public EndReason getEndReason() {
		return endReason;
	}

	public DisconnectedBy getDisconnectedBy() {
		return disconnectedBy;
	}

	public UUID getReservationId() {
		return reservationId;
	}

	public Long getVersion() {
		return version;
	}
}
