# Spec: Guided telephone reservation journey

> Related issues: [#35](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/35), [#36](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/36), [#37](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37)
> Status: #35 implemented and merged ([PR #57](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/pull/57)). #36 ↔ #37 handoff contract agreed on #37 and recorded for mentor review; #36 and #37 implementation pending.
> Last updated: 2026-11-29

---

## Problem

The guided journey must preserve capacity and require explicit confirmation before creating a reservation. [#26](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/26) records the provider research.

## Proposed solution

Connect a guided Voice flow to the existing reservation services. Capture and validate one field at a time, support bounded retries and one-field corrections, offer the other service on the same date when capacity is insufficient, and persist only after explicit final confirmation and atomic revalidation. Keep call and webhook processing safe against repeated events and abandonment. Fill in provider-specific contracts only from the completed, mentor-reviewed [Vonage research spec](vonage-01-contract-verification.spec.md).

## Delivery map

| Issue | Deliverable | Readiness and dependencies |
| --- | --- | --- |
| [#56](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/56) | Provide the shared signature verifier for incoming Vonage Voice webhooks. | Integrated and tested by #35. |
| [#35](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/35) | Handle an incoming call, maintain the minimal call session, and deduplicate repeated events. | Approved: separate Voice controller, `POST` answer/event routes, greeting-only `es-ES` NCCO, PostgreSQL session keyed by call-leg `uuid` with `V3`, 20-minute expiry, 30-day retention with batched cleanup, and the shared #56 verifier (integrated and tested). |
| [#36](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/36) | Ask for the required fields, validate them, handle silence/invalid input, three attempts per field, and one-field correction. | #35 merged. Handoff with #37 agreed (see "Confirmed #36 ↔ #37 handoff decisions"). Owns `V4` (drafts table, `ENDED_WITHOUT_RESERVATION`, technical-failure counter), `CallerInput`, `captureField`, the `/input` route, and draft deletion on abandonment and expiry. |
| [#37](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37) | Read back details, require affirmative confirmation, call #7 for atomic creation, and use #19 for the same-date alternative when needed. | Handoff with #36 agreed and recorded here. Owns `V5` (`reservation_id`), `startConfirmation`/`startAlternative`/`handleConfirmation`/`handleAlternative`, `completeWithReservation`, and the shared failure messages and policy. Close after integration with the merged #36 flow and verification that a confirmation creates at most one reservation. |

The delivery map distinguishes prerequisites for starting each slice from integration requirements for closing it.

## Scope

### In scope

- [ ] Handle the approved incoming-call journey using verified Voice API contracts.
- [ ] Capture first and last name, a caller-confirmed Spanish contact number and its SMS eligibility, reservation date, arrival time, and party size through guided prompts. Ask for the contact number even when caller ID is present.
- [ ] Interpret "today" and "tomorrow" using `Europe/Madrid`; request a concrete, unambiguous date for other expressions, asking for the year if necessary. Accept today or a future date without a maximum booking horizon and read back the full interpreted date.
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

### Confirmed #36 ↔ #37 handoff decisions

The mentor and the #36 and #37 owners agreed the following on [#37](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37) between 2026-11-26 and 2026-11-28:

1. **Capacity during capture.** #36 checks capacity right after `PARTY_SIZE`. When the requested service cannot fit the party, #36 hands control to #37 without consuming an attempt ([decision](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37#issuecomment-7197023090)).
2. **Two entry points into #37, one way back.** #37 is entered on a capacity shortage (partial data) or at `FINAL_CONFIRMATION` with every field valid. #37 returns control through `captureField(session, purpose)`, where `capture_purpose` is `INITIAL`, `ALTERNATIVE_TIME`, `ALTERNATIVE_DATE`, or `CORRECTION`. #36 adds the `SMS_CAPABILITY` step ([proposal](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37#issuecomment-7204874551), [agreement](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37#issuecomment-7218517754)).
3. **Final confirmation attempts.** One prompt plus two retries; only an explicit affirmative answer leads to creation ([decision](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37#issuecomment-7197023090)).
4. **Correction rounds.** A round counts once the requested correction applies a valid new value, with at most two rounds. If the corrected data then lacks capacity, the RN-02 alternatives follow without consuming another round ([decision](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37#issuecomment-7206213333)).
5. **Draft data.** Captured fields (including name and phone number) and the capture counters live in `voice_reservation_drafts`, one row per session. The row is deleted on every terminal transition and on expiry, and its session FK uses `ON DELETE CASCADE` as a safety net ([lifecycle](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37#issuecomment-7221789470), [approval](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37#issuecomment-7225601759)).
6. **Idempotency key.** `reservation_id` is a nullable `UNIQUE` FK to `reservations` on `voice_call_sessions`, not on the draft, so the guard against a second creation survives draft deletion ([agreement](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37#issuecomment-7226045031)).
7. **Atomic confirmation.** `ReservationCreationService.create(...)`, setting `reservation_id`, setting `state = COMPLETED`, deleting the draft, and publishing `TelephoneReservationConfirmed` run in one transaction. The notification listener runs only after commit ([decision](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37#issuecomment-7197023090), [agreement](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37#issuecomment-7226045031)).
8. **Ending without a reservation.** An explicit refusal or exhausted attempts, corrections, or alternatives end in the distinct terminal state `ENDED_WITHOUT_RESERVATION`. `COMPLETED` means a reservation was persisted. #36 adds the value together with its migration, and #37 reuses it ([decision](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37#issuecomment-7225601759), [ownership](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37#issuecomment-7226259213)).
9. **Single terminal path.** `VoiceCallSessionService` owns every terminal transition: `completeWithReservation(session, reservationId)` (#37) and `endWithoutReservation(session)` (#36 and #37). The existing abandonment and expiry handlers also delete the draft ([proposal](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37#issuecomment-7229908243), [agreement](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37#issuecomment-7243294705)).
10. **Parsed caller input.** #36 defines the sealed `CallerInput` type with `Speech(text)`, `NoInput()`, and `ProviderError()`. `ProviderError` maps a documented `speech.error` and does not consume an RN-05 attempt ([proposal](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37#issuecomment-7229908243), [agreement](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37#issuecomment-7243294705)).
11. **Technical failures.** After a backend or provider failure the current step is repeated once, and a second consecutive failure ends the call. The shared `consecutive_technical_failures` draft counter resets when the step progresses and is separate from caller attempts. #37 owns the shared failure messages (`VoiceFailureMessage`) and policy (`TechnicalFailureAction`), and #36 reuses them. The "no reservation was made" message is used only when the application knows nothing was persisted ([decision](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/pull/60#issuecomment-7238871953), [counter](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37#issuecomment-7242742433)).
12. **Migration order.** #36 owns `V4` (drafts table, the widened `state` column with `ENDED_WITHOUT_RESERVATION`, and the counter). #37 owns `V5` (`reservation_id`). #36 is expected to merge first; otherwise the later merge renumbers per [ADR 004](../docs/adr/004-adopt-flyway-migration-coordination-policy.md) ([order](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37#issuecomment-7229908243), [agreement](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37#issuecomment-7243294705)).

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
| #37 → #36 | `captureField(session, capturePurpose)` | #37 needs a new arrival time (`ALTERNATIVE_TIME`), a new date (`ALTERNATIVE_DATE`), or a one-field change (`CORRECTION`). |

- Each method returns the next NCCO for the call.
- `input` is the shared sealed `CallerInput` defined by #36: `Speech(text)`, `NoInput()`, or `ProviderError()`. `NoInput` and unrecognised speech consume an attempt; `ProviderError` and backend failures follow the technical-failure policy instead (RN-05).
- After `captureField`, #36 captures the target field within its attempt limit, revalidates, and continues with the first missing field. When every field is valid it calls `startConfirmation`; on a new capacity shortage it calls `startAlternative`.
- `capture_purpose` is `INITIAL` during the first pass. `ALTERNATIVE_TIME` targets `ARRIVAL_TIME` within the other service's window, `ALTERNATIVE_DATE` targets `RESERVATION_DATE`, and a `CORRECTION` that changes `PHONE_NUMBER` also asks for `SMS_CAPABILITY` again (RN-08).

#### Expiry, retention, and cleanup

- The 20-minute inactivity default is approved. Keep the timeout configurable (`voice.inactivity-timeout`) and use the injected `Clock` for deterministic tests.
- Approved: retain terminal sessions for 30 days (configurable, `voice.retention-period`) to absorb late callbacks and support diagnostics. The provider retry window is not verified, so this is a safety margin rather than a derived value.
- Approved: a scheduled maintenance job marks stale `ACTIVE` sessions `EXPIRED` and deletes terminal sessions older than the retention period in bounded batches (`voice.cleanup-batch-size`).
- A terminal callback that arrives after the record has been cleaned up is treated like any terminal event with no session: a fresh tombstone is persisted (see "State transitions and idempotency"), because it cannot be distinguished from a callback that preceded the first answer. That redundant tombstone is deleted when it reaches the configured retention cutoff.
- Limitation: a delayed `answer` that arrives after cleanup deleted the terminal record cannot be distinguished from a genuine new call and may open a new `ACTIVE` session. This residual risk is documented rather than mitigated until the provider retry window is verified.

### Data and migrations

- Add `V3__create_voice_call_sessions.sql`. Do not modify `V1__create_reservations.sql`; `V2` belongs to #53.
- `V3` is merged and immutable ([ADR 004](../docs/adr/004-adopt-flyway-migration-coordination-policy.md)). #36 adds `V4` (drafts table and the widened `state` column) and #37 adds `V5` (`reservation_id`); the later merge renumbers if the order changes.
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
- `voice_call_sessions` stores only safe session metadata: no raw webhook payloads, names, phone numbers, or tokens. It follows the 30-day retention.
- `voice_reservation_drafts` (`V4`, #36) holds the in-flight reservation data, one row per active session. It is short-lived: the row is deleted on every terminal transition and on expiry, so it is not subject to the 30-day retention.

| Column | Owner | Rule |
| --- | --- | --- |
| Session FK | #36 | `NOT NULL`, `UNIQUE` (one draft per session), `ON DELETE CASCADE` as a safety net. |
| `first_name`, `last_name`, `phone_number`, `sms_capability` | #36 | Nullable until captured; personal data, never logged. |
| `reservation_date`, `arrival_time`, `party_size` | #36 | Nullable until captured. |
| `capture_purpose` | Shared | `INITIAL`, `ALTERNATIVE_TIME`, `ALTERNATIVE_DATE`, or `CORRECTION`; the handoff signal. |
| `step_attempts` | Shared | Caller attempts for the current step (RN-05); reset on every step change. |
| `consecutive_technical_failures` | Shared | `INT NOT NULL DEFAULT 0`; incremented on a backend or provider failure, reset when the step progresses. Separate from `step_attempts`. |
| `correction_rounds_used` | #36 | At most two (RN-04). |
| `alternative_dates_used`, `same_date_offer_date` | #37 | At most two alternative dates; the date on which the other service was already offered (RN-02). Created by `V4` with the rest of the table. |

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

- [ ] For #36/#37, test the guided state transitions, attempt counts, corrections, alternatives, final confirmation, abandonment, and repeated events with provider doubles.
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
- [ ] #37: Verify an explicit confirmation calls #7 once and, in one transaction, sets `reservation_id` and `COMPLETED`, deletes the draft, and publishes one `TelephoneReservationConfirmed`; the listener runs only after commit.
- [ ] #37: Verify that when any step of the confirmation transaction fails, nothing is persisted, no event is published, and the caller hears no confirmation.
- [ ] #37: Verify a repeated confirmation on a session with a `reservation_id` creates no second reservation and publishes no second event.
- [ ] #37: Verify, against PostgreSQL, both orders of the hang-up and confirmation race: a terminal event committed first leaves no reservation; a confirmation committed first stays `COMPLETED`.
- [ ] #37: Verify a later hang-up and repeated callbacks do not change `COMPLETED` or `ENDED_WITHOUT_RESERVATION`.
- [ ] #37: Verify refusal and exhausted confirmation attempts or alternatives end in `ENDED_WITHOUT_RESERVATION` with no `reservation_id` and no draft row.
- [ ] #37: Verify the same-date service offer does not consume an alternative date, at most two alternative dates are accepted, and a capacity shortage after a correction does not consume another correction round.
- [ ] #36/#37: Verify a backend failure or `ProviderError` consumes no caller attempt, repeats the step once, and ends the call on the second consecutive failure; the counter resets when the step progresses. The "no reservation was made" message is used only when nothing was persisted.
- [ ] #36: Verify abandonment and expiry delete the draft row, and that deleting a session cascades to its draft.
- [x] Verify the signature scenarios against the shared #56 verifier (integrated; no double required).

### Manual verification

- [ ] Configure `answer_method=POST` and `event_method=POST` in the Vonage Dashboard.
- [ ] Validate a controlled call manually only after the required account, number, consent, and test access are approved; confirm the greeting and record what was actually tested with redacted evidence.

## Dependencies and notes

- [x] The completed #26 research is the provider baseline.
- [x] #56 provides the shared signature verifier; integrated and tested.
- [x] #53 owns migration `V2`; `V3` does not collide with `develop`.
- [ ] #37 connects the call session to the persisted reservation outcome and sets `COMPLETED`.
- [x] #36 and #37 agreed the handoff contract on [#37](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/37).
- [ ] #36 merges `V4` before #37 merges `V5`, because `V5` and the #37 flow reuse `ENDED_WITHOUT_RESERVATION` and the drafts table. If the order changes, the later merge renumbers per ADR 004.
- Open questions outside #35: the stable idempotency key (`jti` is not retry-stable) and the exact retry/duplicate-delivery schedule.
