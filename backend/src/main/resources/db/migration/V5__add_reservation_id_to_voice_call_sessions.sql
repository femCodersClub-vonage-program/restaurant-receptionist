ALTER TABLE voice_call_sessions
    ADD COLUMN reservation_id UUID;

ALTER TABLE voice_call_sessions
    ADD CONSTRAINT fk_voice_call_sessions_reservation
        FOREIGN KEY (reservation_id) REFERENCES reservations (id),
    ADD CONSTRAINT uq_voice_call_sessions_reservation
        UNIQUE (reservation_id),
    ADD CONSTRAINT chk_voice_call_sessions_reservation_completed
        CHECK ((reservation_id IS NOT NULL) = (state = 'COMPLETED'));
