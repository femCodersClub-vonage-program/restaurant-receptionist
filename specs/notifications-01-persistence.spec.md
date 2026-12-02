# Spec: Reservation confirmation notification journey

> Related issues: [#30](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/30), [#33](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/33), [#34](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/34)
> Branch (#30): `feature/30-notification-persistence`
> Branch (#34): `feature/34-messages-status-callbacks`
> Status: #30 merged in [PR #53](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/pull/53); #33 merged in [PR #63](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/pull/63); #34 merged in [PR #58](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/pull/58).
> Last updated: 2026-11-30

---

## Problem

RN-06 and RN-08 require an SMS request after a confirmed reservation is persisted only when the customer confirms its contact number can receive SMS. A reservation remains confirmed when the number cannot receive SMS or its capability is unknown, and records why no SMS was requested. Request acceptance is distinct from delivery. The initial reservation table has no notification record or status. Provider states and identifiers come from the completed [Vonage contract research](vonage-01-contract-verification.spec.md).

## Proposed solution

Build the journey in bounded slices: persist notification state, request an eligible SMS after a confirmed telephone reservation, and process delivery-status callbacks without duplicate effects. The approved product policy also covers manual reservations, but wiring their SMS trigger follows the telephone journey and requires separately reviewed scope. The #33 request and #34 callback contracts are recorded below. A notification failure never cancels a confirmed reservation.

## Delivery map

| Issue | Deliverable | Readiness and dependencies |
| --- | --- | --- |
| [#56](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/56) | Provide the shared signature verifier for incoming Vonage Messages status callbacks. | Done in [PR #59](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/pull/59); see [ADR-008](../docs/adr/008-verify-signed-vonage-webhooks.md). |
| [#30](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/30) | Persist notification state, both no-request reasons, and correlation data. | Done in [PR #53](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/pull/53), following the [state and schema review](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/pull/53#issuecomment-7035156930). |
| [#33](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/33) | Request one confirmation SMS after an eligible telephone reservation is confirmed and record the provider outcome. Eligibility and no-request handling follow #30; manual triggering remains later work. | The request and outcome handling merged in [PR #63](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/pull/63), and the post-confirmation trigger merged with #37 in [PR #60](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/pull/60). Verify the combined send-to-status journey in #38. |
| [#34](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/34) | Accept verified Messages status events and update the matching notification idempotently. | Done in [PR #58](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/pull/58), with the approved [status callback contract](#approved-status-callback-contract-34) and the shared verifier from #56. Verify the combined send-to-status journey in #38. |

Each issue links back to this spec. The later slices do not expand #30.

## Scope

The scope and acceptance criteria in this section describe the published #30 persistence issue. PR #53 records the approved notification state and correlation decisions. The later slices are specified separately below.

### In scope

- [x] Propose and approve the notification entity/table fields, allowed state transitions, and relationship to a reservation using the verified Messages contract.
- [x] Persist a known request state, provider identifier when returned, and failure category or safe reason when available.
- [x] Keep a confirmed reservation intact when a notification is failed or undeliverable.
- [x] Persist distinct reasons for negative and unknown SMS capability according to the reviewed #30 state mapping. Represented by the two `NOT_REQUESTED_*` states, separate from `REQUEST_FAILED`, `REJECTED`, and `UNDELIVERABLE`.
- [x] Add a new Flyway migration, JPA mapping/repository, and PostgreSQL-backed tests for constraints and retrieval by reservation/provider identifier.

### Out of scope

- [ ] Sending SMS, callback endpoint or signature verification, automated retries, dashboard notification display, RCS, or cancellation.
- [ ] Finalizing provider-specific statuses before the contract research is complete.
- [ ] Storing full SMS content, credentials, raw webhook payloads, or sensitive provider errors.

## Acceptance criteria

- [x] The approved schema associates notification state with its confirmed reservation without changing the reservation status on notification failure.
- [x] The stored states distinguish request acceptance from recipient delivery according to verified Messages behaviour.
- [x] The provider identifier and failure information needed by later callback handling can be stored and retrieved without duplicate or ambiguous correlation.
- [x] Migration and repository behaviour pass PostgreSQL-backed Testcontainers tests, including relevant constraints.
- [x] The issue and implementation PR name the migration file and confirm no version collision with `develop`.

## Later slices: SMS request and status callbacks

### SMS request after confirmation

- Trigger only after a telephone reservation has been persisted as confirmed through #7 and the customer confirms that the contact number can receive SMS. Record the no-request reason when the number cannot receive SMS or its capability is unknown. Do not request a message after rejected, abandoned, or unconfirmed attempts.
- When outbound Messages is disabled, do not create `PENDING` or send a provider request for an otherwise eligible SMS request; do not create a notification record for that skipped send. Still persist the distinct no-request reason for confirmed reservations whose SMS capability is `CANNOT_RECEIVE_SMS` or `UNKNOWN`.
- Use the approved persistence operations from #30 to record a request attempt and its known outcome. Distinguish provider acceptance from recipient delivery.
- Keep the reservation confirmed if the provider request fails, times out, or has an ambiguous outcome. Record `PENDING` before the request, then `ACCEPTED`, `REQUEST_FAILED` only when the request is known not to have been accepted, or `REQUEST_OUTCOME_UNKNOWN` when the outcome is ambiguous. Do not retry an ambiguous request.
- The mentor-approved #33 contract uses Messages v1 with application JWT. An explicit `429` is `REQUEST_FAILED / PROVIDER_REQUEST_REJECTED` and is not retried. A `202` without a usable `message_uuid` may be `REQUEST_OUTCOME_UNKNOWN`; do not retry it, and allow a later callback to resolve it through `client_ref`. Use `PROVIDER_UNAVAILABLE` only when the SDK shows that the request could not reach Vonage; if transmission may have begun, record `REQUEST_OUTCOME_UNKNOWN`.
- Validate the recipient's E.164 format and the pinned SDK's 1000-character text limit before committing `PENDING`; invalid local request data must not leave a pending notification without a provider request.
- Use the notification UUID as `client_ref`. The mentor approved the following customer-facing SMS copy and formats on 2026-11-30:
  - One guest: “Tu reserva está confirmada para el {fecha} a las {hora} para 1 persona. ¡Te esperamos!”
  - More than one guest: “Tu reserva está confirmada para el {fecha} a las {hora} para {n} personas. ¡Te esperamos!”
  - Format the reservation date as `dd/MM/yyyy` and arrival time as `HH:mm` using a 24-hour clock.
  Compose the message in the notifications application layer from the persisted confirmed reservation, and keep it out of the transport adapter. Do not store full SMS content. Automated tests use fictional content. Manual reservations follow the same approved product policy, but their SMS trigger is later work after the telephone journey and needs reviewed issue scope.
- Commit `PENDING` in its own transaction before the Messages request, so an early status callback can find it. Make the request outside any database transaction. Then apply the outcome in a new transaction that loads the notification through the row-locking lookup by `id`. Never hold the lock while waiting for Vonage.
- Record every outcome the entity ignores, in particular a known-not-accepted outcome after a callback. Log only the notification `id` and the failure reason, with no contact number, message content, or provider error body.
- Validate with provider test doubles, including accepted, rejected, failed, and ambiguous request outcomes. No automated test may spend credits by default.

### Delivery-status callbacks

- Match the callback's `message_uuid` to `provider_message_id` first. If no row matches, use `client_ref` to look up the notification UUID. Unknown or ambiguous matches must leave all records unchanged.
- Use the shared verifier from #56 and follow the approved authentication, payload, and retry rules in [Approved status callback contract (#34)](#approved-status-callback-contract-34).
- Apply the approved state transitions idempotently: a repeated callback is a no-op, a callback never regresses a final state, and a callback may resolve `PENDING` or `REQUEST_OUTCOME_UNKNOWN` to the corresponding provider state.
- Load the notification through the row-locking lookups, by `message_uuid` and then by `client_ref`, in the transaction that applies the status. Log ignored callbacks without sensitive data.
- Retain only safe status and failure information; do not store raw webhook bodies or sensitive provider errors.
- Validate authenticated/invalid, duplicate, out-of-order, unknown-correlation, and failure cases with test doubles and PostgreSQL-backed tests where state transitions or constraints are involved.

The linked issues define each later slice's implementation scope; approving a provider contract does not expand #30.

### Approved status callback contract (#34)

The mentor approved this contract on 2026-11-25 in [#34](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/34#issuecomment-7161729420), following the [contract proposal](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/34#issuecomment-7140432038). The state rules, correlation order and row locking above are unchanged.

Endpoint: `POST /api/webhooks/vonage/messages/status`, handled by its own controller in the `notifications` package.

Each request goes through these steps in order. A failed step ends the request:

1. Verify the signature with the shared `WebhookSignatureVerifier` from [#56](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/56) before parsing the body. The verifier receives the `Authorization` header, or `null` when it is absent, and the raw body, or an empty string when there is no body.
2. Read only `message_uuid`, `status`, `channel` and `client_ref`. Ignore every other field, including `to`, `from`, `usage` and `error`.
3. `message_uuid`, `status` and `channel` are required and must be non-blank JSON strings. `client_ref` is optional, but when present it must be a JSON string. `channel` is treated as required because the Messages status reference marks it as required.
4. Only a callback whose `channel` is `sms` can update a notification.
5. Map `status` exactly: `submitted` → `SUBMITTED`, `delivered` → `DELIVERED`, `rejected` → `REJECTED`, `undeliverable` → `UNDELIVERABLE`.
6. Apply the status through the callback service, using the correlation and locking rules above.
7. Respond only after the transaction commits. The controller is not transactional and `spring.jpa.open-in-view` is disabled, so the service transaction commits before the response is built.

| Situation | Response | Notification change |
| --- | --- | --- |
| Missing signature | `503`, so that Vonage retries | None |
| Invalid signature | `401` | None |
| Malformed JSON; a required field is missing, blank or not a string; `client_ref` is not a string | `400` | None |
| Well-formed callback for a channel other than `sms` | `200`, empty body | None |
| Unsupported `status` value | `200`, empty body | None |
| Unknown or ambiguous correlation | `200`, empty body | None |
| Duplicate, out-of-order or final-state callback | `200`, empty body | None |
| Status applied | `200`, empty body, after the transaction commits | Status updated |
| Unexpected error, including a failed commit | `500`, so that Vonage retries | None (rolled back) |

Additional rules:

- **Shared verifier.** The endpoint uses the verifier delivered by #56 ([ADR-008](../docs/adr/008-verify-signed-vonage-webhooks.md)). Real signature verification runs only when it is enabled in the configuration. Otherwise the verifier fails closed and treats every request as unsigned, so the endpoint returns `503`, even for a validly signed callback. Controller tests replace the verifier with a double. Integration tests enable real verification with locally signed fictional fixtures and cover an applied update and a body that differs from the signed one (`401`, no change).
- **Ambiguous correlation.** If `message_uuid` matches a notification and `client_ref` is a valid notification UUID that identifies a different one, the callback is ignored. This applies even when no notification exists with that UUID. A `client_ref` that is missing or is not a canonical UUID is not used for correlation.
- **Exact matching.** `channel` and `status` are matched exactly and are case-sensitive, as documented.
- **Retries.** Vonage retries every non-2xx response, including `400`.
- **Provider errors.** The callback `error` object is neither stored nor logged. Storing provider error codes requires a separate issue and migration.
- **Logging.** Logs contain only the notification `id`, the mapped status and the outcome. Ignored channels and unsupported statuses are logged with fixed labels (`NON_SMS_CHANNEL`, `UNSUPPORTED_STATUS`), never with the received value. Logs never contain `to`, `from`, `message_uuid`, `client_ref`, the request body or the token.
- **Known limitation.** A callback without `client_ref` that arrives while another transaction is resolving the same `PENDING` notification ends as unknown correlation, because its `message_uuid` is not committed yet. [#33](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/33) always sends `client_ref`, and the documentation says it is included in every status callback.

## Business rules and decisions

- Business rules: [RN-06](../docs/business-rules.md#rn-06-confirmation-messages) and [RN-08](../docs/business-rules.md#rn-08-contact-phone-and-sms-eligibility).
- Related ADRs: [ADR-004](../docs/adr/004-adopt-flyway-migration-coordination-policy.md), [ADR-008](../docs/adr/008-verify-signed-vonage-webhooks.md).
- The #33 Messages request and outcome mapping and the #34 callback contract are approved; see [Approved status callback contract (#34)](#approved-status-callback-contract-34). Manual SMS triggering requires separately reviewed scope.

## Technical design

### Backend

Add a `notifications` package with the `ReservationNotification` entity, the `NotificationStatus` and `NotificationFailureReason` enums, and a repository that looks up a notification by reservation and by provider message identifier, including row-locking lookups by notification `id` and by provider message identifier. The entity enforces the approved transitions below. Issue [#30](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/30) adds no service, controller, scheduler, or Vonage client.

### Frontend

No UI change.

### Data and migrations

Add the versioned migration described below and recheck its version against `develop` before requesting review ([ADR-004](../docs/adr/004-adopt-flyway-migration-coordination-policy.md)). Do not alter merged `V1__create_reservations.sql`. Indexes and constraints follow the correlation model below; the two `UNIQUE` constraints also provide the lookup indexes.

#### Schema

The schema, states, transitions, and correlation in these sections were approved by the mentor in [PR #53](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/pull/53) on 2026-11-20. Resolving `PENDING` through an early callback, the reconciliation of a late request outcome, and the row locking were approved in the same pull request on 2026-11-24.

Migration: `V2__create_reservation_notifications.sql`. Checked against `develop` and all remote branches on 2026-11-19; no other migration besides `V1__create_reservations.sql` exists.

Table `reservation_notifications`:

| Column | Type | Rules |
| --- | --- | --- |
| `id` | `UUID` | Primary key, `DEFAULT gen_random_uuid()`. |
| `reservation_id` | `UUID` | `NOT NULL`, `UNIQUE`, foreign key to `reservations(id)`. One notification per reservation; automated retries are out of scope. |
| `status` | `VARCHAR(40)` | `NOT NULL`, restricted by `CHECK` to the states below. |
| `provider_message_id` | `TEXT` | Nullable, `UNIQUE`. Stores the Messages `message_uuid` returned with `202 Accepted`. `TEXT` avoids encoding an unverified identifier format. |
| `failure_reason` | `VARCHAR(40)` | Nullable, restricted by `CHECK` to a closed internal list. No free text or provider error body. |
| `created_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL DEFAULT CURRENT_TIMESTAMP`. |
| `updated_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL DEFAULT CURRENT_TIMESTAMP`; updated by the application on each state change. |

Structural constraints:

- `provider_message_id` is present if and only if `status` is `ACCEPTED`, `SUBMITTED`, `DELIVERED`, `REJECTED`, or `UNDELIVERABLE`.
- `failure_reason` is required when `status` is `REQUEST_FAILED` (`PROVIDER_REQUEST_REJECTED` or `PROVIDER_UNAVAILABLE`) or `REQUEST_OUTCOME_UNKNOWN` (`PROVIDER_OUTCOME_UNKNOWN` only), and absent for every other state, including `REJECTED` and `UNDELIVERABLE`. Provider error codes for those states are not verified; [#34](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/34) may add them with a new migration.
- The table stores no SMS content, contact number, raw request or callback payload, or credential. The reservation's `status` column is never written by notification code.

#### States and transitions

| State | Source | Meaning | Final |
| --- | --- | --- | --- |
| `NOT_REQUESTED_CANNOT_RECEIVE` | RN-08 | The customer said the confirmed contact number cannot receive SMS. No request is made. | Yes |
| `NOT_REQUESTED_CAPABILITY_UNKNOWN` | RN-08 | The customer did not know whether the number can receive SMS. No request is made. | Yes |
| `PENDING` | Application | Committed before the Messages request, so that a crash or timeout leaves a trace and an early status callback can find it through `client_ref`. A status callback can resolve it. | No |
| `REQUEST_FAILED` | Messages request | The request is known not to have been accepted (refused by Vonage, or no connection was established). Requires a `failure_reason`. | Yes |
| `REQUEST_OUTCOME_UNKNOWN` | Messages request | The outcome is ambiguous (timeout, interrupted response, or server error): Vonage may still have accepted the request. Requires `PROVIDER_OUTCOME_UNKNOWN`. A later status callback can resolve it. | No |
| `ACCEPTED` | Messages `202 Accepted` | Vonage accepted the request and returned a `message_uuid`. This is not delivery. | No |
| `SUBMITTED` | Status callback `submitted` | Passed to a messaging provider. This is not delivery. | No |
| `DELIVERED` | Status callback `delivered` | Delivered to the recipient. | Yes |
| `REJECTED` | Status callback `rejected` | Rejected by the provider. | Yes |
| `UNDELIVERABLE` | Status callback `undeliverable` | Could not be delivered. | Yes |

Allowed transitions:

- `PENDING` → `ACCEPTED` (with `provider_message_id`), `REQUEST_FAILED` (with `failure_reason`), or `REQUEST_OUTCOME_UNKNOWN` (with `PROVIDER_OUTCOME_UNKNOWN`).
- `PENDING`, `ACCEPTED`, or `REQUEST_OUTCOME_UNKNOWN` → `SUBMITTED`, `DELIVERED`, `REJECTED`, or `UNDELIVERABLE`.
- `SUBMITTED` → `DELIVERED`, `REJECTED`, or `UNDELIVERABLE`.
- Resolving `PENDING` or `REQUEST_OUTCOME_UNKNOWN` through a callback stores the callback's `message_uuid` as `provider_message_id` and clears `failure_reason`.
- A final state has no outgoing transition. Both no-request states are created directly as final.

Rules for provider status updates (applied by [#34](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/34)):

- A repeated status equal to the current one is a no-op.
- A status received for a notification already in a final state is ignored rather than rejected, because the reviewed documentation does not guarantee callback ordering or exactly-once delivery.
- A request-side transition that is invalid for the current state (for example, marking a no-request notification as accepted) is a programming error and fails explicitly.
- `failure_reason` values: `PROVIDER_REQUEST_REJECTED` (Vonage refused the request), `PROVIDER_UNAVAILABLE` (the SDK proves the request could not reach Vonage), and `PROVIDER_OUTCOME_UNKNOWN` (transmission may have begun, so acceptance is unknown; do not retry). The HTTP and transport mapping is recorded under [SMS request after confirmation](#sms-request-after-confirmation).
- These rules are enforced by the notification entity and covered by unit tests in [#30](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/30); [#33](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/33) and [#34](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/34) call them rather than redefining them.

Reconciling a request outcome that arrives after a callback:

- A status callback can be correlated through `client_ref` before [#33](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/33) records the outcome of the request. The later outcome never regresses the provider status:
  - `202 Accepted` with the same `message_uuid` is a no-op.
  - `202 Accepted` with a different `message_uuid` means inconsistent provider data. It fails explicitly and changes nothing.
  - An ambiguous outcome, or one classified as known not accepted, is a no-op, and the provider status is kept. A known-not-accepted outcome after a callback is an inconsistency, which #33 records safely: notification `id` and failure reason only, with no contact number, message content, or provider error body.
- The request-side operations report whether they changed the notification, like provider status updates, so callers can record ignored outcomes.

#### Correlation

- Lookup by reservation: `reservation_id` is unique, so it returns at most one notification.
- Lookup by provider message: `provider_message_id` is unique and set once Vonage returns `202 Accepted`, or when a callback resolves `PENDING` or `REQUEST_OUTCOME_UNKNOWN`, so a status callback matches at most one notification by `message_uuid`.
- Fallback by `client_ref`: [#33](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/33) sends the notification `id` as the Messages `client_ref`, which the documentation says is included in every status callback. When no stored `provider_message_id` matches, [#34](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/34) looks the notification up by that `id`. No additional column is needed. A callback that matches neither must not modify any notification.
- The entity stores the reservation identifier as a plain `UUID` without a JPA association; the database foreign key enforces the relationship. This keeps notification code from loading or modifying a `Reservation`.

#### Concurrency

- Preparing a notification locks the confirmed reservation row while checking for and creating its unique notification. Concurrent attempts serialize; only the attempt that creates `PENDING` can proceed to a provider request.
- The request outcome ([#33](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/33)) and a status callback ([#34](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/34)) can be processed at the same time for the same notification. Without coordination, the last write wins and could regress a provider status to `ACCEPTED`.
- The repository provides row-locking lookups (`SELECT ... FOR UPDATE`) by notification `id` and by `provider_message_id`. Like the reservation capacity lock, they require an active transaction.
- #33 and #34 load the notification through these lookups in the transaction that applies the outcome. The updates are then applied one after the other, and the entity rules make the result independent of their order.
- The lock is held only while reading and updating the notification, never while waiting for the Messages request.

### Vonage integration

The [research spec](vonage-01-contract-verification.spec.md) supplies documented message identifiers, lifecycle states, and callback behaviour. Issue #30 makes no external request. The #33 send adapter and #34 callback follow their approved contracts; the mentor-approved production SMS wording and formats are recorded in [SMS request after confirmation](#sms-request-after-confirmation).

## Security and data handling

Store only data needed for status and diagnostics. Avoid raw personal data in failure text, logs, fixtures, and migration examples. Use fictional reservation details in tests.

## Accessibility and UX

Not applicable; no UI change.

## Testing

### Automated

- [x] Testcontainers tests verify migration, persistence, correlation lookup, constraints, and a failed notification leaving its reservation confirmed.
- [x] Unit tests cover state-transition rules if those rules are implemented in this issue.

### Manual verification

- [x] Review the schema and state mapping against the completed official-contract evidence.
- [x] Check the proposed migration version against current `develop` before implementation and review.

## Dependencies and environment

- [x] The completed [Vonage contract research](vonage-01-contract-verification.spec.md) supplies the provider baseline.
- [x] Depends on the existing [#4](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/4) reservation model. Coordinate with [#7](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/7) for the post-persistence workflow.

## Notes

PR #53 records the approved persistence design. The delivery map links the merged request and callback implementations.
