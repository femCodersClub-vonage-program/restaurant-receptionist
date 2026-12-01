package com.restaurantreceptionist.voice;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Objects;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.restaurantreceptionist.notifications.SmsEligibility;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "voice_reservation_drafts")
public class VoiceReservationDraft {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "session_id", nullable = false, updatable = false)
	private UUID sessionId;

	@Column(name = "first_name")
	private String firstName;

	@Column(name = "last_name")
	private String lastName;

	@Column(name = "phone_number")
	private String phoneNumber;

	@Enumerated(EnumType.STRING)
	@Column(name = "sms_capability", length = 40)
	private SmsEligibility smsCapability;

	@Column(name = "reservation_date")
	private LocalDate reservationDate;

	@Column(name = "arrival_time")
	private LocalTime arrivalTime;

	@Column(name = "party_size")
	private Short partySize;

	@Column(name = "correction_rounds_used", nullable = false)
	private int correctionRoundsUsed;

	@Column(name = "alternative_dates_used", nullable = false)
	private int alternativeDatesUsed;

	@Column(name = "same_date_offer_date")
	private LocalDate sameDateOfferDate;

	@Column(name = "step_attempts", nullable = false)
	private int stepAttempts;

	@Enumerated(EnumType.STRING)
	@Column(name = "capture_purpose", length = 40)
	private CapturePurpose capturePurpose;

	@Column(name = "consecutive_technical_failures", nullable = false)
	private int consecutiveTechnicalFailures;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected VoiceReservationDraft() {
	}

	private VoiceReservationDraft(UUID sessionId) {
		this.sessionId = Objects.requireNonNull(sessionId, "sessionId must not be null");
	}

	public static VoiceReservationDraft create(UUID sessionId) {
		return new VoiceReservationDraft(sessionId);
	}

	public void positionAt (CapturePurpose purpose){
		if (purpose == null) throw new IllegalArgumentException("Can not resume capture because current purpose is null");
		this.capturePurpose = purpose;
		setStepAttempts(0);
		setConsecutiveTechnicalFailures(0);
	}

	public void clearAttemptsAndFailures(){
		setStepAttempts(0);
		setConsecutiveTechnicalFailures(0);
	}

	public void incrementTechnicalFailures(){
		if (consecutiveTechnicalFailures >= 2) throw new IllegalArgumentException("consecutiveTechnicalFailures can not be incremented because its value is equal or greater 2");
		this.consecutiveTechnicalFailures++;
	}

	public void incrementStepAttempts(){
		if (stepAttempts >= 3) throw new IllegalArgumentException("stepAttempts can not be incremented because its value is already equal or greater than 3");
		this.stepAttempts++;
	}

	public UUID getId() {
		return id;
	}

	public UUID getSessionId() {
		return sessionId;
	}

	public String getFirstName() {
		return firstName;
	}

	public void setFirstName(String firstName) {
		this.firstName = firstName;
	}

	public String getLastName() {
		return lastName;
	}

	public void setLastName(String lastName) {
		this.lastName = lastName;
	}

	public String getPhoneNumber() {
		return phoneNumber;
	}

	public void setPhoneNumber(String phoneNumber) {
		this.phoneNumber = phoneNumber;
	}

	public SmsEligibility getSmsCapability() {
		return smsCapability;
	}

	public void setSmsCapability(SmsEligibility smsCapability) {
		this.smsCapability = smsCapability;
	}

	public LocalDate getReservationDate() {
		return reservationDate;
	}

	public void setReservationDate(LocalDate reservationDate) {
		this.reservationDate = reservationDate;
	}

	public LocalTime getArrivalTime() {
		return arrivalTime;
	}

	public void setArrivalTime(LocalTime arrivalTime) {
		this.arrivalTime = arrivalTime;
	}

	public Short getPartySize() {
		return partySize;
	}

	public void setPartySize(Short partySize) {
		this.partySize = partySize;
	}

	public int getCorrectionRoundsUsed() {
		return correctionRoundsUsed;
	}

	public void setCorrectionRoundsUsed(int correctionRoundsUsed) {
		this.correctionRoundsUsed = correctionRoundsUsed;
	}

	public int getAlternativeDatesUsed() {
		return alternativeDatesUsed;
	}

	public void setAlternativeDatesUsed(int alternativeDatesUsed) {
		this.alternativeDatesUsed = alternativeDatesUsed;
	}

	public LocalDate getSameDateOfferDate() {
		return sameDateOfferDate;
	}

	public void setSameDateOfferDate(LocalDate sameDateOfferDate) {
		this.sameDateOfferDate = sameDateOfferDate;
	}

	public int getStepAttempts() {
		return stepAttempts;
	}

	public void setStepAttempts(int stepAttempts) {
		if (stepAttempts < 0) throw new IllegalArgumentException("stepAttempts cannot be negative");
		if (stepAttempts > 3) throw new IllegalArgumentException("stepAttempts cannot be greater than 3");
		this.stepAttempts = stepAttempts;
	}

	public CapturePurpose getCapturePurpose() {
		return capturePurpose;
	}

	public void setCapturePurpose(CapturePurpose capturePurpose) {
		this.capturePurpose = capturePurpose;
	}

	public int getConsecutiveTechnicalFailures() {
		return consecutiveTechnicalFailures;
	}

	public void setConsecutiveTechnicalFailures(int consecutiveTechnicalFailures) {
		if (consecutiveTechnicalFailures < 0) throw new IllegalArgumentException("consecutiveTechnicalFailures cannot be negative");
		if (consecutiveTechnicalFailures > 2) throw new IllegalArgumentException("consecutiveTechnicalFailures cannot be greater than 2");
		this.consecutiveTechnicalFailures = consecutiveTechnicalFailures;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}
}
