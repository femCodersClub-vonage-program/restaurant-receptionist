package com.restaurantreceptionist.voice;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface VoiceReservationDraftRepository extends JpaRepository<VoiceReservationDraft, UUID> {

	Optional<VoiceReservationDraft> findBySessionId(UUID sessionId);

	void deleteBySessionId(UUID sessionId);
}
