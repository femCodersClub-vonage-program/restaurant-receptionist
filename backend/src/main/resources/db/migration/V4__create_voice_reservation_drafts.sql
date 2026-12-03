ALTER TABLE voice_call_sessions
    DROP CONSTRAINT chk_voice_call_sessions_state;

ALTER TABLE voice_call_sessions
    ALTER COLUMN state TYPE VARCHAR(25);

ALTER TABLE voice_call_sessions
    ADD CONSTRAINT chk_voice_call_sessions_state
        CHECK (state IN ('ACTIVE', 'ABANDONED', 'COMPLETED', 'EXPIRED', 'ENDED_WITHOUT_RESERVATION'));

ALTER TABLE voice_call_sessions
    ADD COLUMN current_turn_id TEXT;

CREATE TABLE voice_reservation_drafts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id UUID NOT NULL,
    first_name TEXT,
    last_name TEXT,
    phone_number TEXT,
    sms_capability VARCHAR(40),
    reservation_date DATE,
    arrival_time TIME WITHOUT TIME ZONE,
    party_size SMALLINT,
    correction_rounds_used INTEGER NOT NULL DEFAULT 0,
    alternative_dates_used INTEGER NOT NULL DEFAULT 0,
    same_date_offer_date DATE,
    step_attempts INTEGER NOT NULL DEFAULT 0,
    capture_purpose VARCHAR(40),
    consecutive_technical_failures INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_voice_reservation_drafts_session
        UNIQUE (session_id),
    CONSTRAINT fk_voice_reservation_drafts_session
        FOREIGN KEY (session_id) REFERENCES voice_call_sessions (id) ON DELETE CASCADE,
    CONSTRAINT chk_voice_reservation_drafts_sms_capability
        CHECK (sms_capability IS NULL OR sms_capability IN ('CAN_RECEIVE_SMS', 'CANNOT_RECEIVE_SMS', 'UNKNOWN')),
    CONSTRAINT chk_voice_reservation_drafts_capture_purpose
        CHECK (capture_purpose IS NULL OR capture_purpose IN ('INITIAL', 'ALTERNATIVE_TIME', 'ALTERNATIVE_DATE', 'CORRECTION')),
    CONSTRAINT chk_voice_reservation_drafts_party_size
        CHECK (party_size IS NULL OR (party_size BETWEEN 1 AND 30))
);
