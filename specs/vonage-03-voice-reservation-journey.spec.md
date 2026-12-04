# Spec: Guided telephone reservation journey

> Related issues: [#35](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/35), [#36](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/36), [#37](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37)
> Status: #35 implemented (PR #57); #36 implemented (PR #64); #37 merged into `develop` in [PR #60](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/pull/60).
> Last updated: 2026-12-02

---

## Problem

The guided journey must preserve capacity and require explicit confirmation before creating a reservation. [#26](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/26) records the provider research.

## Proposed solution

Connect a guided Voice flow to the existing reservation services. Capture and validate one field at a time, support bounded retries and one-field corrections, offer the other service on the same date when capacity is insufficient, and persist only after explicit final confirmation and atomic revalidation. Keep call and webhook processing safe against repeated events and abandonment. Fill in provider-specific contracts only from the completed, mentor-reviewed [Vonage research spec](vonage-01-contract-verification.spec.md).

## Delivery map

| Issue | Deliverable | Readiness and dependencies |
| --- | --- | --- |
| [#56](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/56) | Provide the shared signature verifier for incoming Vonage Voice webhooks. | Integrated and tested by #35. |
| [#35](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/35) | Handle an incoming call, maintain the minimal call session, and deduplicate repeated events. | Implemented (PR #57): separate Voice controller, `POST` answer/event routes, greeting-only `es-ES` NCCO, PostgreSQL session keyed by call-leg `uuid` with `V3`, 20-minute expiry, 30-day retention with batched cleanup, and the shared #56 verifier (integrated and tested). |
| [#36](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/36) | Ask for the required fields, validate them, handle silence/invalid input, three attempts per field, and one-field correction. | Implemented (PR #64): `/input` capture, draft storage, retry handling, and the agreed handoff to #37. |
| [#37](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37) | Read back details, require affirmative confirmation, call #7 for atomic creation, and use #19 for the same-date alternative when needed. | Merged into `develop` in [PR #60](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/pull/60). Automated and manual verification are distinguished below. |

The delivery map distinguishes prerequisites for starting each slice from integration requirements for closing it.

## Scope

### In scope

- [ ] Handle the approved incoming-call journey using verified Voice API contracts.
- [ ] Capture first and last name, a caller-confirmed Spanish contact number and its SMS eligibility, reservation date, arrival time, and party size through guided prompts. Ask for the contact number even when caller ID is present.
- [ ] Interpret "today" and "tomorrow" using `Europe/Madrid`; request a concrete, unambiguous date for other expressions, asking for the year if necessary. Treat weekday expressions such as "next Friday" as invalid input. Accept today or a future date without a maximum booking horizon and read back the full interpreted date.
- [ ] Validate date, time, service, and capacity using the shared backend rules; do not make the Voice channel a second source of truth.
- [ ] Allow one initial question and up to two retries per field. Permit at most two successful one-field correction rounds after the initial summary, each followed by revalidation and another summary; end without persistence on a third correction request.
- [ ] Offer the other service on the same date when the requested service cannot fit the party; allow at most two caller-proposed alternative dates after the initial date. A same-date service offer does not consume an alternative date.
- [ ] Require explicit affirmative confirmation before calling the #7 confirmed-reservation service. Handle final capacity loss without false confirmation.
- [ ] Avoid duplicate creation from repeated webhooks or confirmations and avoid creation after pre-persistence abandonment.
- [ ] After successful persistence, hand off to the separately specified notification journey without treating SMS failure as reservation failure.

### Out of scope

- [ ] Conversational AI, DTMF, automatic date search, complex natural-language date handling, and post-MVP cancellation or modification.
- [ ] Reimplementing the capacity or transactional persistence logic owned by #6 and #7.
- [ ] SMS request or status-callback implementation, which belong to the [notification journey](notifications-01-persistence.spec.md).
- [ ] Inventing a fallback for unsupported Spanish speech before mentor review of #26 findings. Caller-ID and contact-number policy is approved in RN-08.

## Acceptance scenarios to refine after #26

- [ ] A caller supplies valid details, confirms the readback, and receives an accurate result only after #7 persists one confirmed reservation.
- [ ] A full requested service leads to the RN-02 same-date alternative through #19; final confirmation still revalidates capacity.
- [ ] An invalid field, silence, or unrecognised input consumes only that field's allowed attempts; the third failed attempt ends the call without persistence.
- [ ] A single-field correction updates the summary and revalidates affected rules before another explicit confirmation.
- [ ] Two correction rounds are allowed; a third request ends without persistence. Two alternative dates are allowed after the initial date; no accepted option ends without persistence.
- [ ] A hidden or incorrect caller ID does not block a reservation when the caller supplies and confirms a valid contact number. An unknown or negative SMS-capability answer does not block confirmation or trigger a message; correcting the number requires a new capability answer.
- [ ] A repeated webhook or confirmation does not create a second reservation; a hang-up before persistence creates none.
- [ ] Backend or provider failure is distinguished from invalid caller input and never produces a false confirmation.

## Business rules and decisions

- Business rules: [RN-01 to RN-06 and RN-08](../docs/business-rules.md), especially RN-02 to RN-05 and RN-08.
- Related services: [#6](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/6), [#7](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/7), and [#19](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/19).
- The mentor has approved no maximum booking horizon for the MVP, bounded date expressions, contact-number and SMS eligibility policy, two correction rounds, two alternative dates, and no business-duplicate restriction. These are separate from provider-contract verification and do not make a blocked slice ready for implementation.
- Provider behaviour is taken from the completed [contract verification spec](vonage-01-contract-verification.spec.md) and the current official references cited there. Documented behaviour, locally tested behaviour, and unverified hypotheses stay distinct.

### Confirmed #35 entry and session decisions

The mentor confirmed the following for #35 on 2026-11-23:

1. A separate Voice `VoiceCallSessionController` owns `POST /api/webhooks/vonage/voice/answer` and `POST /api/webhooks/vonage/voice/event`. The Answer webhook must be configured as `POST` in the Vonage Dashboard; the #51 controlled test used the `GET` default.
2. The minimal call session is stored in PostgreSQL, keyed by the call-leg `uuid`, with `conversation_uuid` kept for correlation. The migration is `V3__create_voice_call_sessions.sql`; [#53](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/53) owns `V2`.
3. Signature verification uses the shared verifier owned by [#56](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/56). The real verifier is integrated and tested; the JWT library is selected in #56.
4. Every publicly exposed Voice endpoint requires a valid signature, including the demo. A missing signature returns `503` so Vonage can retry with a signed request; an invalid signature returns `401`. Neither case mutates session state. When `application_id` is present, it must match the configured application.
5. Session creation uses a unique constraint on `uuid` plus optimistic locking with `@Version`. Two simultaneous `answer` requests create one session, and a repeated `answer` preserves the current step. A `completed` that arrives before a delayed `answer` must prevent the later request from opening an active session.
6. Inactivity expiry defaults to 20 minutes and is configurable. Terminal-session retention (30 days, configurable) and batched cleanup through a scheduled job are approved and implemented; late-callback handling is documented below.
7. #35 returns a short `es-ES` greeting NCCO and omits `bargeIn`. #36 adds the first question and the working `/input` callback, with `speech.language` set to `es-ES`.
8. A hang-up before reservation persistence ends the call without a reservation; a hang-up after a confirmed reservation is persisted preserves it. `disconnected_by` is diagnostic only. #37 connects call state to the reservation outcome.

### Confirmed #36 ↔ #37 handoff and draft decisions

Agreed with the #37 owner and the mentor (2026-11-29; field order, technical-failure handling, and the `/input` deduplication contract confirmed 2026-11-30). The implementation of this handoff is in PR #60.

1. **Draft storage.** The mentor approved a separate 1:1 `voice_reservation_drafts` table keyed by the call session, not columns on `voice_call_sessions`. It holds the in-flight capture fields (name, phone, SMS capability, date, time, party size) and the flow counters; these values are never written to logs. The session keeps only safe metadata and, once #37 sets it, `reservation_id`; `reservation_id` lives only on `voice_call_sessions` as a nullable `UNIQUE` FK to `reservations` and is **not** stored in the draft.

2. **Handoff directions.**
   - #36 → #37: after `PARTY_SIZE`, if `checkPartyFit` returns `InsufficientCapacity`, hand control to #37 with date, time, and party size saved; name, phone, and SMS capability may still be empty. This handoff does not consume an RN-05 attempt.
   - #37 → #36: with a `capture_purpose` of `INITIAL`, `ALTERNATIVE_TIME`, `ALTERNATIVE_DATE`, or `CORRECTION`. #36 captures the target field, revalidates, continues with the first missing field, and returns the summary (or hands back again on a new capacity shortage).
   - #7 keeps revalidating capacity atomically at the end.

3. **Field order.** The approved order is reservation date → arrival time → party size → first name → last name → phone number → SMS capability, with the capacity check immediately after `PARTY_SIZE`. This matches the merged `CurrentStep` order from #57 and the #60 handoff, and avoids requesting personal data when no table is available and the caller accepts no alternative.

4. **Final confirmation.** One prompt plus two retries (RN-05) cover silence or ambiguity. A third failure or an explicit refusal ends the call without a reservation (`ENDED_WITHOUT_RESERVATION`). Backend/provider failures do not consume an RN-05 attempt.

5. **Draft lifecycle.** The draft row is deleted (not nulled) at every terminal transition:
   - `COMPLETED`: immediately after #7 persists the durable copy in `reservations`.
   - `ENDED_WITHOUT_RESERVATION` (rejected): on the terminal transition.
   - `ABANDONED`: on the terminal event.
   - `EXPIRED`: by the 20-minute inactivity job.

   `voice_reservation_drafts.session_id` uses `ON DELETE CASCADE` as a safety net when ended sessions are purged after the ~30-day retention period.

6. **Terminal state and single cleanup path.** #36 adds `CallState.ENDED_WITHOUT_RESERVATION` in its migration for explicit refusal and for exhausted attempts, correction rounds, or alternatives; `COMPLETED` stays reserved for a persisted reservation. `V4` widens `state` from `VARCHAR(20)` to `VARCHAR(25)`, updates its CHECK constraint, and updates the entity column length. `VoiceCallSessionService` owns every terminal transition: `completeWithReservation(session, reservationId)` (#37) and `endWithoutReservation(session)` (#36/#37) delete the draft in the same transaction; #36 also adapts abandonment and expiry to the same path.

7. **Idempotency and notifications.** A single transaction performs `#7.create(...)`, sets `reservation_id`, sets `state = COMPLETED`, deletes the draft, and publishes `TelephoneReservationConfirmed(reservationId, smsEligibility)`. The listener is `@TransactionalEventListener(AFTER_COMMIT)`, so a notification failure never reverts the reservation. A repeated confirmation is guarded by `(state == COMPLETED && reservation_id != null)`, yielding at most one reservation and one event; `@Version` covers races (the loser rolls back and returns the same success). A hang-up racing a confirmation follows the same rule: if `completed` commits first the confirmation rolls back (no reservation, no event); if the confirmation commits first, the event does not downgrade `COMPLETED`. Voice success is reported only after commit (RN-06), and the readback never promises SMS delivery (RN-08). #37 adds no Messages API logic; the consumer belongs to #33/#30.

8. **SMS capability type (RN-08).** The draft's `sms_capability` stores the shared `SmsEligibility` enum from the `notifications` package introduced by PR #63 (#33): `CAN_RECEIVE_SMS`, `CANNOT_RECEIVE_SMS`, and `UNKNOWN`. The caller's answer maps one-to-one (yes → `CAN_RECEIVE_SMS`, no → `CANNOT_RECEIVE_SMS`, no clear answer → `UNKNOWN`), so #36 stores it directly instead of defining a separate Voice enum. #37 passes it as `TelephoneReservationConfirmed(reservationId, smsEligibility)`, and #33 receives it through `ReservationNotificationRequestService.request(UUID reservationId, SmsEligibility eligibility)` with no translation step.

9. **Corrections and alternatives.** A correction changes one field at a time, revalidates, produces a new summary, and requires fresh confirmation; it counts only when a valid value is applied (RN-04), with a maximum of two rounds. Changing the phone number asks for SMS capability again (RN-08). A correction that leaves no capacity counts the round and triggers RN-02; offering another service or date does not consume another round. The other service is offered only if it has capacity and at least one future arrival time on the requested date; this is checked again when the caller accepts. If the other service was already offered, is full, or its arrival window has ended, ask for another date while either of the two alternative dates remains, otherwise end without a reservation. The alternative-date counter advances only when the caller supplies a valid date different from the currently checked date. Repeating that date is an invalid RN-05 attempt, not an alternative date; changing service does not consume an alternative date.

10. **Error handling and the technical-failure policy.**
    - `CallerInput` is the shared sealed type owned by #36 and reused by #37: `Speech(String text)`, `NoInput()`, and `ProviderError()` (a provider `speech.error`, not a caller attempt).
    - A `ProviderError` (from `speech.error`) and backend/database failures never consume an RN-05 attempt and never imply a confirmation (RN-06).
    - A provider error is recordable: return `200` with a retry NCCO (`REPEAT_STEP`). The shared `consecutive_technical_failures` counter (`INT NOT NULL DEFAULT 0`, in `voice_reservation_drafts`, `V4`) increments only for recordable failures and resets to `0` when the step progresses; `TechnicalFailureAction.after(previousConsecutiveFailures)` returns `REPEAT_STEP` on the first failure and `END_CALL` on a second consecutive failure (`ENDED_WITHOUT_RESERVATION`).
    - A database/backend failure returns a retryable `503`; the transaction rolls back, so nothing is applied and the counter stays unchanged. The "second consecutive failure ends the call" rule therefore applies only to recordable failures; for a database failure, retries are possible, not guaranteed.
    - Approved: as part of #36, correct #35 to return `503` (not `500`) on retryable persistence failures, with tests and spec updates. Unexpected failures stay distinct.
    - The shared Spanish messages in `VoiceFailureMessage` (`RETRY_STEP`, `RETRY_CONFIRMATION`, `END_CALL`, `END_CALL_OUTCOME_UNKNOWN`) are reused by both flows.
    - #37 builds the shared backend/provider-failure NCCO builder in the `voice` package; #36 reuses it. It never consumes an attempt nor suggests a confirmation.

11. **Column ownership (`voice_reservation_drafts`).**

    | Owner | Columns |
    | --- | --- |
    | #36 | `first_name`, `last_name`, `phone_number`, `sms_capability` (`SmsEligibility`: `CAN_RECEIVE_SMS`/`CANNOT_RECEIVE_SMS`/`UNKNOWN`), `reservation_date`, `arrival_time`, `party_size`, `correction_rounds_used` |
    | #37 | `alternative_dates_used`, `same_date_offer_date`, and `reservation_id` (on `voice_call_sessions`, not the draft) |
    | Shared | `step_attempts` (reset per step), `capture_purpose` (handoff signal), `consecutive_technical_failures` (reset on step progress) |

    The draft table is created once in #36's `V4`, so the owner labels above are logical: the two #37 draft columns are created in `V4` but written by #37.

12. **Steps and interfaces.**
    - `/api/webhooks/vonage/voice/input` is #36's and dispatches by `current_step`: capture steps route to #36, confirmation/alternative steps to #37's service.
    - `GuidedCaptureFlow` (#36) exposes `resumeCapture(session, purpose)`, `resumeCorrection(session, field)`, and `captureField(session, input)`. `ReservationConfirmationFlow` (#37) exposes `startConfirmation(session)` (all fields valid), `startAlternative(session)` (capacity shortage), and input handlers for confirmation, correction-field selection, and alternatives. These return a `CaptureResult`; `VoiceCaptureService` turns it into the next NCCO and persists the new turn token.
    - `FINAL_CONFIRMATION` remains #37's entry point in the shared `CurrentStep` enum; #36 never dispatches it. #36 adds `SMS_CAPABILITY` (RN-08) between `PHONE_NUMBER` and `FINAL_CONFIRMATION`.

13. **Migrations.** Merged #36 owns `V4`, which creates `voice_reservation_drafts` with all draft columns — including the #37-owned `alternative_dates_used`, `same_date_offer_date`, and `consecutive_technical_failures` — and applies the `ENDED_WITHOUT_RESERVATION` state change. #37 adds `V5`, which only adds `reservation_id` on `voice_call_sessions`.

14. **Process.** The mentor approved storage, lifecycle, the `503` correction, the original #37 caller-facing wording, and the repeated-date retry wording (2026-12-02). #36 is merged; #37 integrates its `CallerInput`, draft model, and `ENDED_WITHOUT_RESERVATION` without duplicating them. PR #60 includes PostgreSQL-backed `/input` tests.

## Technical design

### Backend

#### Controller, routes, and methods

Add a `VoiceCallSessionController` for the Voice webhooks, separate from `ReservationCreationController` (dashboard consumer). The consumers, lifecycle, and authentication differ, so keeping them apart avoids coupling the two integrations.

| Method | Route | Purpose |
| --- | --- | --- |
| `POST` | `/api/webhooks/vonage/voice/answer` | Answer webhook; creates the call session and returns the NCCO that starts the call. |
| `POST` | `/api/webhooks/vonage/voice/event` | Call event webhook; updates the session idempotently. |

- `answer_method=POST` must be configured in the Vonage Dashboard. The event webhook already defaults to `POST`.
- `/api/webhooks/vonage/voice/input` belongs to #36 and is not implemented in #35.
- Both handlers are idempotent and must not depend on callback ordering.

#### Answer NCCO in #35

Return a short `es-ES` greeting and omit `bargeIn`:

```json
[
  {
    "action": "talk",
    "text": "Le damos la bienvenida a Restaurant Receptionist. Este servicio le permite hacer una reserva por teléfono.",
    "language": "es-ES"
  }
]
```

#36 adds the first question and the `input` action with its `/input` callback, and sets `speech.language` to `es-ES`. #35 does not return an `input` action.

#### Guided capture (#36): prompt, speech-input, silence, unrecognised-input, and error contracts

#36 asks for the approved fields one at a time and adds the working `/input` callback. The contracts below are taken from the completed #26 research and the #51 controlled proof; documented, locally tested, and unverified behaviour stay distinct, as RN-05 requires distinguishing recognition, validation, backend, and provider errors.

The approved fields, captured in order, are: reservation date, arrival time, party size, first name, last name, a caller-confirmed Spanish contact number, and whether it can receive SMS. The capacity check runs immediately after party size, so personal fields are not requested when no table is available and the caller accepts no alternative. The SMS-capability answer is stored directly as the shared `SmsEligibility` enum (see "Confirmed #36 ↔ #37 handoff and draft decisions"), not as a separate Voice enum.

##### Prompt and speech-input NCCO

Each field is presented as one `talk` action immediately followed by one `input` action:

```json
[
  { "action": "talk", "text": "<field prompt in Spanish>", "language": "es-ES" },
  {
    "action": "input",
    "type": [ "speech" ],
    "eventUrl": [ "<backend>/api/webhooks/vonage/voice/input/{turnId}" ],
    "eventMethod": "POST",
    "speech": { "language": "es-ES", "startTimeout": 10, "endOnSilence": 2.0, "maxDuration": 60 }
  }
]
```

- `talk` uses `"language": "es-ES"`; `bargeIn` is omitted (default `false`), so the full prompt plays before input starts.
- `input` uses `"type": ["speech"]`; `eventUrl` must be an array; `eventMethod` defaults to `POST`. The `/input` endpoint returns the next NCCO — an `input` action always expects a replacement NCCO, not an empty `2xx`.
- `{turnId}` is an opaque, server-generated per-turn token (UUIDv4 / 128-bit `SecureRandom`, non-PII). #36 stores it as `current_turn_id` on the session and puts it in the path of the input `eventUrl`; the path is used because custom query parameters are documented for `GET` only and POST retry handling is not explicit.
- `startTimeout`, `endOnSilence`, and `maxDuration` bound each attempt and use the documented defaults shown above; they are tunable per field if needed.
- Documented: `type`, `eventUrl` (array), `eventMethod`, and the speech settings `startTimeout`/`endOnSilence`/`maxDuration`/`saveAudio` come from the official NCCO reference. `speech.language` and `context` are legacy parameters documented in the ASR guide, while the current reference favours `provider`/`providerOptions` (Google or Deepgram).
- Tested (#51): a fixed `es-ES` prompt played clearly and produced a speech callback for a date, an arrival time, and a party size.
- Unverified: name recognition accuracy, silence in practice, unrestricted wording, and a provider-based (`provider`/`providerOptions`) configuration.

##### Input callback, turn-token deduplication, and the `CallerInput` mapping

The `/input` callback is a `POST` whose body carries a `speech` object plus the call identifiers (`uuid`, `conversation_uuid`, `timestamp`). The `speech` object documents three fields:

| Documented field | Meaning | #36 mapping |
| --- | --- | --- |
| `results` | Array of `{ text, confidence }` candidates (`confidence` 0.0–1.0). | `CallerInput.Speech(text)` from the highest-confidence candidate. |
| `timeout_reason` | `start_timeout` (nothing said), `end_on_silence_timeout` (stopped speaking), or `max_duration`. | `CallerInput.NoInput()` when no recognised text is present. |
| `error` | Recognition/provider error message (for example `ERR1: Failed to analyze audio`). | `CallerInput.ProviderError()`. |

`CallerInput` is the shared parsed-input type owned by #36 and reused by #37's confirmation flow:

```java
public sealed interface CallerInput {
    record Speech(String text) implements CallerInput {}
    record NoInput() implements CallerInput {}
    record ProviderError() implements CallerInput {}
}
```

- A non-empty `results` is a successful capture even when a timeout reason is present (the caller spoke and something was recognised); the timeout reason is then diagnostic only.
- An empty `results` (with or without `end_on_silence_timeout`) is an unrecognised input. The provider does not decide the RN-05 three-attempt policy; the application maps outcomes to attempts.

**Deduplication key: the per-turn token.** The callback `timestamp` is not used as an idempotency key: it is documented as sent, but there is no guarantee that it uniquely identifies an input or that it stays unchanged across retries. #36 uses the `current_turn_id` it controls instead:

- When a prompt is emitted, #36 generates a new `turn_id` and stores it as `voice_call_sessions.current_turn_id`.
- Given an active session resolved by `uuid`, if the path token matches `current_turn_id`, it is the input being awaited: process it and, in the same transaction, apply the value/attempt, advance the step, and set the next `current_turn_id`.
- If the token does not match (an older or unknown turn), it is a replay or stale callback: do not re-apply or re-count anything; re-issue the current prompt with the current token.
- The same token delivered twice: the first delivery commits and advances; the second no longer matches and is ignored.
- Concurrent duplicates are serialized by `@Version` on the session: only one transaction commits; the loser reloads and sees the new token, so it is treated as a replay.
- `timestamp` is kept only for observability/logging, not as a dedupe key.

A single `current_turn_id` column is enough because there is only one pending turn per call. The optional `last_processed_turn_id` is omitted unless a concrete need emerges.

##### Silence and unrecognised input

| Outcome | Provider signal | Attempt handling |
| --- | --- | --- |
| Silence | `timeout_reason: start_timeout` | Consumes one RN-05 attempt. |
| Recognised speech | non-empty `results` | Validate the value; a valid value advances the step, an invalid one consumes one attempt. |
| Unrecognised speech | empty `results` (optionally with `end_on_silence_timeout`) | Consumes one RN-05 attempt. |

- Each field allows one initial question and up to two retries (three attempts). The third failed attempt ends the call without a reservation (`ENDED_WITHOUT_RESERVATION`).
- Documented: the three `timeout_reason` values and the `results`/`confidence` shape.
- Tested (#51): only that a callback was received for three fictional phrases; the temporary harness did not store or evaluate transcripts, so silence and no-match payloads were not observed.
- Unverified: the practical silence and no-match payload, and whether `end_on_silence_timeout` with empty `results` reliably indicates unrecognised Spanish speech.

##### Errors: provider vs backend

| Aspect | Provider error (`speech.error`) | Database/backend failure |
| --- | --- | --- |
| What happened | Vonage recognition failed; the webhook was delivered and the database is healthy. | Our persistence/backend failed. |
| Can it be recorded? | Yes. | No; the transaction rolls back. |
| Response | `200` + retry NCCO (`REPEAT_STEP`); a second consecutive failure ends the call (`END_CALL`, `ENDED_WITHOUT_RESERVATION`). | Retryable `503`. |
| Caller attempt (RN-05) | Never consumed. | Never consumed. |

- A `speech.error` maps to `CallerInput.ProviderError()` and repeats the step. It never consumes an RN-05 attempt and never implies a confirmation (RN-06). It increments only `consecutive_technical_failures`, never `step_attempts`.
- The technical-failure counter (`consecutive_technical_failures`, `INT NOT NULL DEFAULT 0`, in `voice_reservation_drafts`) resets to `0` when the step progresses. `TechnicalFailureAction.after(previousConsecutiveFailures)` returns `REPEAT_STEP` on the first failure and `END_CALL` on a second consecutive failure.
- When persistence itself fails, the counter cannot be persisted either: the transaction rolls back, nothing is applied or counted, and the counter stays unchanged. The "second consecutive failure ends the call" rule therefore applies only to recordable failures.
- A backend/database persistence failure returns a retryable `503` (not `500`). This #35 follow-up was implemented and tested in merged #36. Unexpected failures stay distinct. Retries are possible, not guaranteed.
- A standalone error webhook (`reason`, no `status`) is already acknowledged and logged as `PROVIDER_ERROR` by #35; it does not signal that the call has ended and consumes no attempt.
- The spoken message comes from `VoiceFailureMessage` (`RETRY_STEP` for capture; `RETRY_CONFIRMATION`, `END_CALL`, or `END_CALL_OUTCOME_UNKNOWN` for confirmation), all `es-ES`. #37 builds the shared backend/provider-failure NCCO builder; #36 reuses it. It never consumes an attempt nor suggests a confirmation.

##### Missing `uuid` and late callbacks

- The session is keyed by the call-leg `uuid`. A callback without `uuid` is not resolved or mutated using the turn token alone: #36 does not look up or change any session, does not count an attempt, and does not apply a value.
- It logs `conversation_uuid`, `timestamp`, and the category safely (no PII) and returns `200` with a fixed `es-ES` terminal talk NCCO that apologises and ends the call. It does not return `5xx` (a retry cannot add the missing `uuid`) nor `4xx` (it would not help the caller).
- Because the NCCO accepts speech only, the documented missing-`uuid` DTMF-timeout case should not occur; this is defense in depth.
- A callback for an active session with a stale turn token is ignored and receives the current prompt with the current token; it does not apply the stale input. A callback after the session has ended returns a safe terminal `es-ES` NCCO (a completed reservation repeats the confirmation).

#### Signature verification

- Apply the shared verifier from #56 to both routes. The verifier owns JWT-library choice and claim parsing.
- Both routes read the raw body and the `Authorization` header, verify them with `WebhookSignatureVerifier` before parsing, and return `503` (missing) or `401` (invalid) without parsing the body or changing state. The controller slice test replaces the verifier with a `@MockitoBean`; the integration tests enable real verification with locally signed fictional fixtures.
- Verification runs only when enabled in the configuration. Otherwise the verifier fails closed and treats every request as unsigned, so the endpoints return `503` even for a validly signed request.
- A missing signature (no `Authorization` header, no `Bearer` scheme, or no JWT) returns `503` so Vonage can attempt a signed retry; session state is unchanged.
- An invalid signature (HMAC mismatch, unsupported `alg`/`typ`, wrong `iss`, or `application_id` mismatch when the claim is present) returns `401`; session state is unchanged.
- The documented rare unsigned callback is treated as a missing signature: return `503`, do not process it, and allow the retry.
- Do not add a fail-open switch for public endpoints. Signature enforcement applies to the demo as well.

#### Call event handling

| Event | #35 handling |
| --- | --- |
| `started`, `ringing` | Acknowledge and log; no session change. |
| `answered` | If a session exists, confirm it; otherwise acknowledge and log without creating one. The `answer` webhook is authoritative for creation. |
| `completed` | Mark an active session terminal as `ABANDONED` unless #37 has already set `COMPLETED`; record `disconnected_by` as a diagnostic. If no session exists, persist a minimal terminal tombstone so a delayed `answer` cannot open an active session. |
| `rejected`, `failed` | Same terminal handling. Map the `detail` value to a known diagnostic category (`INVALID_NUMBER`, `RESTRICTED`, `DECLINED`, `THROTTLED`, `CANNOT_ROUTE`, `NUMBER_OUT_OF_SERVICE`, `INTERNAL_ERROR`, or `UNRECOGNIZED`) and store that category as `end_reason`. If `uuid` is absent (documented for `rejected`), acknowledge and log only. |
| `input` | Not in #35; implemented in #36. |
| `transfer` | Acknowledge; not applicable. |
| Error webhook (`reason`) | Log safely as a provider error; do not count it as a caller attempt and do not create a reservation. Acknowledge and log only — an error webhook reports a provider-side error and does not signal that the call has ended. |
| Other documented statuses (`busy`, `cancelled`, `unanswered`, `reconnecting`, `reconnected`, `timeout`, `record`, `human`/`machine`) | Acknowledge and log; mutate state only through a terminal event above. |
| Neither `status` nor `reason` | Acknowledge and log with the `UNRECOGNIZED` category; no state change and no `5xx`. |

Diagnostic categories, not raw strings: `end_reason` stores only the known categories listed above; the raw `detail` and `reason` values are mapped and never copied into logs or stored data. The `reason` value of an error webhook is logged only as the `PROVIDER_ERROR` category.

The `detail` field is documented per status: `unanswered` carries `unavailable` and `timeout`, `rejected` carries `invalid_number`, `restricted`, `declined`, and `throttled`, and `failed` carries `cannot_route`, `number_out_of_service`, and `internal_error`. Only the terminal statuses (`rejected`, `failed`) map their `detail` to `end_reason`; the non-terminal `unanswered` values are never persisted. For CPS throttling the `detail` may append extra text after `throttled` (for example `"throttled, see knowledge article …"`), so the mapping matches on the leading token.

#### State transitions and idempotency

| Situation | Existing session | Result |
| --- | --- | --- |
| Valid answer, new `uuid` | none | Create `ACTIVE`, set the initial `current_step`, and return the greeting NCCO. |
| Two simultaneous answers | one inserted | One insert wins; the other re-reads it; both return the current-step NCCO. |
| Repeated answer | `ACTIVE` | No change; preserve `current_step`; return the current-step NCCO. |
| `answered` | `ACTIVE` | No change. |
| `completed` / `rejected` / `failed` | `ACTIVE` | Set terminal `ABANDONED`, `terminal_at`, `end_reason`, and `disconnected_by` when present. Do not downgrade `COMPLETED`. |
| Terminal event with `uuid` | none | Create a minimal terminal tombstone (`ABANDONED`) so a later answer cannot open an active session; acknowledge and log. |
| Delayed answer | terminal | Do not open an active session or change the terminal row; acknowledge without reopening. |
| Duplicate or out-of-order event | any | No regression; acknowledge. |
| No update for 20 minutes | `ACTIVE` | Set `EXPIRED` and `terminal_at`. |
| Event on terminal state | `ABANDONED` / `COMPLETED` / `EXPIRED` / `ENDED_WITHOUT_RESERVATION` | No change; acknowledge. |

- Rely on the unique `uuid` constraint and catch `DataIntegrityViolationException` (or use `INSERT ... ON CONFLICT`) so a concurrent answer re-reads the winning row.
- Use `@Version` for updates. On an optimistic-lock conflict, the failed transaction rolls back first and the handler then re-reads in a fresh transaction and re-evaluates; apply only a non-regressing transition.
- Session creation and event updates run in transactions.
- A terminal event that finds no session is handled the same way regardless of why no session exists. When the `answer` webhook never arrived (or `completed` arrived first), the tombstone is required so a delayed `answer` cannot reopen the call. When the record was already deleted by cleanup, the event is indistinguishable from that case, so a redundant tombstone is persisted and is deleted when it reaches the configured retention cutoff.

#### HTTP responses

| Code | Condition |
| --- | --- |
| `200` with NCCO | Valid answer, including a repeated answer on an active session; return the current-step NCCO. |
| `204` | A terminal event (`completed`, `rejected`, or `failed`) that changes an active session to `ABANDONED`. |
| `204` | A terminal event with a `uuid` that arrives before `/answer`; a terminal tombstone is persisted so a later answer cannot open an active session. |
| `204` | A duplicate or ignored event, a delayed answer on a terminal tombstone, or an event with an unknown or absent `uuid` that can only be logged; no state change. |
| `503` | Missing signature (no header, no `Bearer` scheme, or no JWT), including the documented unsigned-callback edge case. No state change; Vonage may retry. |
| `401` | Invalid signature or claims, or an `application_id` mismatch. No state change. |
| `400` | Malformed callback payload, such as an answer without required documented fields. No state change. |
| `5xx` | Database or unexpected failure, so Vonage retries. |

An event with an unknown or absent `uuid` is acknowledged rather than rejected, so it neither triggers retries nor creates application state. The terminal-tombstone rule above is the only exception.

#### Call outcome

- #35 records call-session state only; it does not write a reservation and does not call `ReservationCreationService`.
- A hang-up before persistence terminates the session without a reservation. A later hang-up after #37 has persisted a confirmed reservation preserves it; terminal states never regress.
- `disconnected_by` is diagnostic: `user` and `platform` do not encode whether a reservation was persisted.
- #37 connects the recorded call state to the actual reservation outcome. Every terminal path deletes the draft row (see the confirmed handoff decisions):

| Outcome | Owner | Transition | `state` | `reservation_id` |
| --- | --- | --- | --- | --- |
| Explicit confirmation persisted by #7 | #37 | `completeWithReservation(session, reservationId)`, in the same transaction as `ReservationCreationService.create(...)` | `COMPLETED` | Set |
| Explicit refusal, or exhausted attempts, corrections, or alternatives | #36 or #37 | `endWithoutReservation(session)` | `ENDED_WITHOUT_RESERVATION` | Null |
| `completed`, `rejected`, or `failed` before persistence | #35 event handler (draft deletion added by #36) | Existing terminal handling | `ABANDONED` | Null |
| No update within the inactivity timeout | #35 scheduler (draft deletion added by #36) | `expireStaleSessions()` | `EXPIRED` | Null |

- Terminal states never regress. A hang-up after `COMPLETED` or `ENDED_WITHOUT_RESERVATION` changes nothing.
- Hang-up and confirmation can race. If the terminal event commits first, the confirmation transaction fails on `@Version` and rolls back, so no reservation is created and no event is published. If the confirmation commits first, the later event does not downgrade `COMPLETED`.
- A repeated confirmation on a session that already has a `reservation_id` does not call #7 again and does not publish a second `TelephoneReservationConfirmed`.
- The caller hears a confirmed result only after the transaction commits. When a confirmation attempt fails and the session cannot show whether a reservation was persisted, #37 uses the neutral failure message rather than claiming success or "no reservation".

#### #36 ↔ #37 handoff contract

`/api/webhooks/vonage/voice/input` belongs to #36 and dispatches by `current_step`: capture steps go to #36, and `FINAL_CONFIRMATION` and any later #37 steps go to #37. `current_step` has no `CHECK` constraint, so #37 can add its own `CurrentStep` values without a migration.

| Direction | Method | Called when |
| --- | --- | --- |
| #36 → #37 | `startConfirmation(session)` | Every field is valid; #37 reads back the summary and asks for final confirmation. |
| #36 → #37 | `startAlternative(session)` | Capacity is insufficient after `PARTY_SIZE` or after a correction; #37 offers the other service or asks for another date (RN-02). |
| `/input` → #37 | `handleConfirmation(session, input)` | The caller answers the summary. |
| `/input` → #37 | `handleAlternative(session, input)` | The caller answers the alternative offer. |
| #37 → #36 | `resumeCapture(session, purpose)` or `resumeCorrection(session, field)` | #37 needs a new arrival time (`ALTERNATIVE_TIME`), a new date (`ALTERNATIVE_DATE`), or a one-field change (`CORRECTION`). |

- Each flow method returns a `CaptureResult`. `VoiceCaptureService` emits the next NCCO, including a new turn token for each prompt.
- `input` is the shared sealed `CallerInput` defined by #36: `Speech(text)`, `NoInput()`, or `ProviderError()`. `NoInput` and unrecognised speech consume an attempt; `ProviderError` and backend failures follow the technical-failure policy instead (RN-05).
- After `captureField`, #36 captures the target field within its attempt limit, revalidates, and continues with the first missing field without asking again for values already known. When every field is valid it returns `SummaryReady`, which `VoiceCaptureService` hands to `startConfirmation`; on a new capacity shortage it returns `CapacityShortage`, which starts the alternative flow.
- `capture_purpose` is `INITIAL` during the first pass. `ALTERNATIVE_TIME` accepts an `ARRIVAL_TIME` only within the offered other service's window; an answer in the original service's window is an invalid caller attempt and leaves the original time in place. `ALTERNATIVE_DATE` targets `RESERVATION_DATE`; the currently checked date is rejected as an invalid caller attempt, and only a valid different date consumes one of the two alternative dates. A `CORRECTION` that changes `PHONE_NUMBER` also asks for `SMS_CAPABILITY` again (RN-08).

#### Expiry, retention, and cleanup

- The 20-minute inactivity default is approved. Keep the timeout configurable (`voice.inactivity-timeout`) and use the injected `Clock` for deterministic tests.
- Approved: retain terminal sessions for 30 days (configurable, `voice.retention-period`) to absorb late callbacks and support diagnostics. The provider retry window is not verified, so this is a safety margin rather than a derived value.
- Approved: a scheduled maintenance job marks stale `ACTIVE` sessions `EXPIRED` and deletes terminal sessions older than the retention period in bounded batches (`voice.cleanup-batch-size`).
- A terminal callback that arrives after the record has been cleaned up is treated like any terminal event with no session: a fresh tombstone is persisted (see "State transitions and idempotency"), because it cannot be distinguished from a callback that preceded the first answer. That redundant tombstone is deleted when it reaches the configured retention cutoff.
- Limitation: a delayed `answer` that arrives after cleanup deleted the terminal record cannot be distinguished from a genuine new call and may open a new `ACTIVE` session. This residual risk is documented rather than mitigated until the provider retry window is verified.

### Data and migrations

- Add `V3__create_voice_call_sessions.sql`. Do not modify `V1__create_reservations.sql`; `V2` belongs to #53.
- `V3` and #36's `V4` are merged and immutable ([ADR 004](../docs/adr/004-adopt-flyway-migration-coordination-policy.md)). #37 adds `V5` (`reservation_id`).
- Minimal `voice_call_sessions` table:

| Column | Type | Rule |
| --- | --- | --- |
| `id` | `UUID` | Primary key, `DEFAULT gen_random_uuid()`. |
| `uuid` | `TEXT` | `NOT NULL`, unique call-leg identifier. |
| `conversation_uuid` | `TEXT` | Nullable; stored for correlation when present. |
| `state` | `VARCHAR(20)` in `V3`; widened by `V4` | `ACTIVE`, `ABANDONED`, `COMPLETED`, or `EXPIRED`. `V4` (#36) adds `ENDED_WITHOUT_RESERVATION` (25 characters) to the column length, the `CHECK` constraint, and the entity mapping. |
| `reservation_id` | `UUID` | Added by `V5` (#37). Nullable, `UNIQUE`, FK to `reservations(id)`. Set only by `completeWithReservation` together with `COMPLETED`; it is the idempotency guard for repeated confirmations. |
| `current_step` | `VARCHAR(64)` | Nullable; preserved across repeated answers. |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL`, default `CURRENT_TIMESTAMP`. |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL`, default `CURRENT_TIMESTAMP`. |
| `terminal_at` | `TIMESTAMPTZ` | Nullable; set on terminal transition from the event `timestamp`, or the server clock when that field is absent. |
| `end_reason` | `TEXT` | Nullable; safe diagnostic category only. Stores the mapped category for `rejected`/`failed` (`INVALID_NUMBER`, `RESTRICTED`, `DECLINED`, `THROTTLED`, `CANNOT_ROUTE`, `NUMBER_OUT_OF_SERVICE`, `INTERNAL_ERROR`, or `UNRECOGNIZED`); null for `completed`. Raw `detail`/`reason` values are never stored. |
| `disconnected_by` | `VARCHAR(20)` | Nullable; diagnostic only. |
| `version` | `BIGINT` | `NOT NULL DEFAULT 0` for optimistic locking. |

- Add a checked `state` constraint, a unique constraint/index on `uuid`, an index on `conversation_uuid`, and an index on `terminal_at` for cleanup.
- Store only safe session metadata. Do not store raw webhook payloads, names, phone numbers, or tokens.
- Add `V4__create_voice_reservation_drafts.sql` (#36) with the 1:1 `voice_reservation_drafts` table and the `ENDED_WITHOUT_RESERVATION` state change: widen `state` from `VARCHAR(20)` to `VARCHAR(25)`, update its CHECK constraint to include the new value, and update the `VoiceCallSession` entity's `state` column length to match.
- `voice_reservation_drafts` is keyed 1:1 by the session (`session_id` `UNIQUE` FK, `ON DELETE CASCADE`), holds the in-flight capture fields and flow counters, and is deleted (not nulled) at every terminal transition. Column ownership is listed under "Confirmed #36 ↔ #37 handoff and draft decisions"; exact SQL types are finalized in the `V4` migration. `reservation_id` is added later by #37's `V5` on `voice_call_sessions`, not on the draft.

### Vonage integration

- The Answer webhook must return an NCCO JSON array. It defaults to `GET` and is configurable to `POST`; #35 requires `POST` in the Dashboard configuration.
- The event webhook defaults to `POST` and is expected to be acknowledged with a `2xx`.
- Answer and event callbacks expose the call-leg `uuid` and `conversation_uuid`. Event callbacks also include a `timestamp` in ISO 8601 format. `completed` includes `disconnected_by` (`user` or `platform`). `rejected` may arrive without a `uuid` before a call resource exists. #35 uses the event `timestamp` to populate `terminal_at` and falls back to the server clock when the field is absent.
- Signed webhooks use an `Authorization: Bearer` JWT with `alg: HS256`, `iss: "Vonage"`, `api_key`, optional `application_id`, and an optional `payload_hash`. The exact verification implementation belongs to #56.
- Official references: [Voice webhook reference](https://developer.vonage.com/en/voice/voice-api/webhook-reference), [NCCO reference](https://developer.vonage.com/en/voice/voice-api/ncco-reference), and [signed webhooks](https://developer.vonage.com/en/getting-started/concepts/webhooks).
- Still unverified locally: practical Spanish recognition accuracy, the exact retry and duplicate-delivery ordering, and whether the JWT `jti` is retry-stable. Do not use `jti` as an idempotency key.

### Frontend

No dashboard change is included in this feature.

## Security and data handling

Every publicly exposed Voice endpoint requires the signed JWT enforced by the shared #56 verifier: missing signatures return `503` and invalid signatures return `401`, without state changes. Keep the API key, signature secret, application ID, and private keys in local configuration only. Use fictional caller data in tests and documentation. Do not log tokens, full webhook payloads, names, or phone numbers. `voice_call_sessions` stores only safe session metadata. Names and phone numbers exist only in `voice_reservation_drafts` while the call is active; they are never logged and the row is deleted on every terminal transition and on expiry. After confirmation, the durable copy lives in `reservations`, and `TelephoneReservationConfirmed` carries only the reservation ID and SMS capability, not the name or phone number.

## Testing and validation

### Automated

- [x] For #36/#37, test guided state transitions, attempt counts, corrections, alternatives, final confirmation, abandonment, and repeated events with provider doubles and focused PostgreSQL-backed `/input` tests.
- [x] Verify a valid answer creates one `ACTIVE` session with the initial `current_step` and returns the `es-ES` greeting NCCO without `bargeIn` or `input`.
- [x] Verify two simultaneous answers against PostgreSQL create one session and both return the current-step NCCO.
- [x] Verify a repeated answer preserves `current_step` and does not create a second session.
- [x] Verify `completed` before a delayed answer persists a terminal tombstone and the later answer does not open an active session.
- [x] Verify `completed`, `rejected`, and `failed` terminate an active session, duplicate or out-of-order events do not regress state, and unknown or absent `uuid` is acknowledged and logged; only terminal events create a tombstone.
- [x] Verify two concurrent terminal events terminate the same session exactly once, and that the losing transaction rolls back before the handler re-reads in a fresh transaction.
- [x] Verify that an event with neither `status` nor `reason` is acknowledged without a `5xx`, and that raw `detail`/`reason` values are mapped to categories rather than stored or logged verbatim.
- [x] Verify a missing signature returns `503`, an invalid signature or claims and an `application_id` mismatch return `401`, and valid signed requests are processed; rejected requests leave state unchanged.
- [x] Verify the 20-minute inactivity expiry with the injected `Clock`, and that the scheduled job deletes terminal sessions older than the retention period in bounded batches while keeping recent ones.
- [x] Verify a database failure returns `5xx` so Vonage can retry.
- [x] Use PostgreSQL-backed Testcontainers tests for persisted state, constraints, and concurrency.
- [x] #37: A signed `/input` confirmation against PostgreSQL creates one reservation, sets `reservation_id` and `COMPLETED`, deletes the draft, and requests one notification. Separate transaction tests verify that the listener runs only after commit.
- [x] #37: Transaction tests roll back reservation creation when the session is no longer active; listener tests do not request a notification after rollback.
- [x] #37: Repeated and concurrent duplicate confirmation callbacks create no second reservation and request no second notification.
- [x] #37: PostgreSQL-backed `/input` tests cover hang-up before confirmation and hang-up after a committed confirmation. A concurrent hang-up/confirmation test verifies a consistent terminal outcome regardless of which request commits first; duplicate input is also covered.
- [x] #37: Signed `/input` refusal and exhausted confirmation attempts end in `ENDED_WITHOUT_RESERVATION` without a reservation or draft; unit tests cover exhausted alternatives.
- [x] #37: Unit tests cover the same-date service offer, its remaining arrival window at offer and acceptance, a date that expires during the call, the two-date limit, rejection of the currently checked date without consuming that limit, and capacity shortage after a correction. Guided capture tests cover the other service's arrival window and reuse of known fields; a signed `/input` test covers acceptance and confirmation of the other service.
- [x] #36/#37: Unit tests verify that a `ProviderError` repeats the current capture, offer, or confirmation step once without consuming a caller attempt and ends the call on the second consecutive failure. A unit test verifies that entering final confirmation resets the technical-failure counter.
- [ ] #36/#37: The full retry and termination sequence for an actual backend failure and the choice of caller-facing wording based on the persisted outcome have not been verified together. A controller test verifies the persistence-error response, and separate unit tests cover the failure messages.
- [x] #36/#37: PostgreSQL-backed tests verify that hanging up before confirmation deletes the draft and that deleting a session cascades to its draft.
- [x] #36: The expiry integration test verifies the stale session becomes `EXPIRED` while a recent session remains active. A service unit test verifies that expiry calls draft deletion.
- [ ] #36: A PostgreSQL-backed expiry check that starts with an existing draft and confirms its removal is still pending.
- [x] Verify the signature scenarios against the shared #56 verifier (integrated; no double required).

### Manual verification

- [ ] Configure `answer_method=POST` and `event_method=POST` in the Vonage Dashboard.
- [ ] Validate a controlled call manually only after the required account, number, consent, and test access are approved; confirm the greeting and record what was actually tested with redacted evidence.

## Dependencies and notes

- [x] The completed #26 research is the provider baseline.
- [x] #56 provides the shared signature verifier; integrated and tested.
- [x] #35 is implemented (PR #57); `V3` is merged.
- [x] #53 owns migration `V2`; #36 owns `V4` (drafts + `ENDED_WITHOUT_RESERVATION`) and #37 owns `V5` (`reservation_id`).
- [x] The #36 ↔ #37 handoff was implemented in PR #60 and merged into `develop`.
- [x] PR #60 connects the call session to the persisted reservation outcome and verifies the `COMPLETED` state with automated PostgreSQL-backed tests.
- [x] #36 includes the approved #35 follow-up: change the persistence-failure handler from `500` to `503` (the answer webhook retries on `429/503/504`, the event webhook on `429/502/503/504`), with tests and spec updates. Unexpected failures stay distinct, and retries are described as possible, not guaranteed.
- Open questions outside #35: the exact retry/duplicate-delivery schedule. `/input` deduplication no longer depends on it: it uses the opaque per-turn token, not `timestamp` or `jti`.
