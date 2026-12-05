# Restaurant Receptionist MVP Specification

## Status

This document defines the initial MVP baseline for a pilot application. The pilot is time-boxed to approximately six weeks, so the MVP prioritizes a complete and reliable reservation journey over broader restaurant-management features. The MVP uses a fictional restaurant and test data. It may be deployed for demonstration purposes, but it is not intended to handle real customer data or real restaurant reservations. The agreed technology stack is recorded in the [README](../README.md) and [ADR-001](adr/001-initial-technology-stack.md).

The [Vonage contract research](../specs/vonage-01-contract-verification.spec.md) records the approved provider contracts and their limitations. The [demo runbook](guides/demo-runbook.md#verification-log) records the local live verification separately from automated coverage.

## Problem

During peak service hours, restaurant staff may be unable to answer incoming calls. Each missed call can become a missed reservation and lost revenue.

The same problem can occur before opening hours, when staff may be preparing the restaurant, cleaning, preparing food, or completing operational tasks and cannot answer the phone.

## Goal

Demonstrate a complete telephone reservation journey for one fictional restaurant:

1. Receive a reservation call.
2. Collect the customer's name, phone number, date, arrival time, and party size.
3. Validate the requested time and capacity.
4. Obtain explicit confirmation from the customer.
5. Persist the reservation without duplicates or overselling capacity.
6. Request an SMS confirmation when the confirmed contact number can receive SMS.
7. Display the reservation and capacity in a basic staff dashboard, including manual reservation creation through the same backend validation rules.

## Scope

### In scope for the MVP

- Guided IVR flow using Vonage Voice API.
- Speech-recognition-based data capture, subject to validation of Spanish support and reliability.
- One fictional restaurant.
- Lunch and dinner services with independent capacity measured in guests, not number of reservations.
- Explicit confirmation before persistence.
- A maximum of three attempts for each captured field.
- Guided correction of one captured field at a time.
- Capacity revalidation and atomic persistence for concurrent reservation attempts.
- Idempotent handling of repeated webhooks or confirmations.
- Persistent notification status and error recording.
- A dashboard that shows reservations by date and service, ordered by arrival time, plus calculated capacity and manual reservation creation.
- Tests for the critical business rules.

### Out of scope for the MVP

- Conversational AI agent.
- Table allocation, table rotation, or duration management.
- Multiple restaurants.
- Automatic search for alternative dates.
- RCS, Verify API, and Silent Authentication.
- Use as a real restaurant service, real customer data, or public dashboard access.
- Login and authentication.
- Reservation cancellation or modification.
- Notification retries, RCS-to-SMS fallback, DTMF input, and advanced natural-language date handling.

## Business rules

### Reservation data

Each reservation captures:

- Customer first and last name.
- Phone number.
- Reservation date.
- Arrival time.
- Party size.

Each reservation requires a confirmed Spanish contact number. In the telephone flow, ask for that number even if caller ID is available, and ask whether it can receive SMS. Caller ID alone is not a confirmed contact number. The MVP does not create a separate customer record or restrict separate reservations that share a name or phone number.

### Date and time validity

- The fictional restaurant uses the `Europe/Madrid` time zone.
- A reservation date must be today or a future date in that time zone. The MVP has no maximum booking horizon; a limit may be considered after the MVP.
- The telephone flow interprets "today" and "tomorrow" in the restaurant's time zone. For other requests it obtains an unambiguous date, asking for the year when needed; weekday phrases are treated as invalid input. The complete date is read back before final confirmation. Speech-capture feasibility remains subject to #26.
- For a reservation on the current local date, the arrival time must be strictly later than the local time at final validation before persistence. A time that is current or already passed is invalid.

### Service hours

The initial fictional restaurant schedule is:

| Service | Reservation arrival window |
| --- | --- |
| Lunch | 13:00–16:00 |
| Dinner | 20:00–23:30 |

These windows determine the service and are not restaurant closing hours. Both endpoints are inclusive: lunch accepts arrival times from 13:00 through 16:00, and dinner accepts arrival times from 20:00 through 23:30. Arrival times use minute precision.

### Capacity

- Each date has independent lunch and dinner capacity.
- The initial demo capacity is 30 guests for lunch and 30 guests for dinner.
- Capacity is calculated in guests, not reservations.
- Party size must be a whole number of at least one guest.
- Available places equal service capacity minus the sum of guests in confirmed reservations for that date and service.
- Arrival time does not change capacity within a service.
- The system must revalidate capacity and persist the reservation atomically before confirming it to the customer.
- A reservation must not be confirmed when the requested party exceeds available capacity.

### Alternatives

When the requested service is full for the requested party size:

1. Offer the other service on the same date.
2. If the customer declines or it is also full, ask for another date.

The caller may propose up to two alternative dates after the initial date. Offering the other service on a given date does not use an alternative date. If no option is accepted, end the call without creating a reservation.

The MVP does not automatically search for available dates or offer another time within the same full service.

### Confirmation and corrections

- Read the captured details to the customer and require an explicit affirmative confirmation before persisting a reservation.
- When a customer requests a correction, ask which single field must change and capture only that value.
- Revalidate service hours and capacity whenever date, time, or party size changes.
- Read the updated summary and request confirmation again.
- Allow at most two correction rounds per call after the first summary, changing one field per round. Invalid attempts to capture the corrected value still follow the per-field limit below. A request for a third correction ends the call without a reservation.

### Errors and abandonment

- Allow one initial question plus up to two retries for each field after silence, an unrecognised response, or an invalid value.
- End the call politely without creating a reservation after the third failed attempt for that field.
- Do not count a database or external-service failure as a failed customer input attempt.
- If the caller hangs up before persistence, do not create a reservation. If the caller hangs up after persistence, keep the reservation.
- A requested arrival time outside both service windows is invalid: explain the valid windows and count it as an invalid attempt for that field.

### Notifications

- After persistence, request a reservation confirmation through Vonage Messages API only when the customer confirms that the contact number can receive SMS. If the number cannot receive SMS or its capability is unknown, retain the confirmed reservation without requesting a message and record the reason.
- If final capacity revalidation fails, do not persist or confirm the reservation; follow the alternatives flow.
- A notification failure must not delete or cancel the reservation.
- Persist the notification's known state and any failure reason.
- Distinguish a request accepted by Vonage from confirmed delivery to the recipient.
- Distinguish a deliberately skipped SMS from a request or delivery failure. Never promise delivery when confirming the reservation by voice.
- Track the SMS request outcome separately from delivery. See the [implemented notification states and transitions](../specs/notifications-01-persistence.spec.md#states-and-transitions).

### Dashboard

The dashboard must:

- Show reservations for a selected date, grouped by service and ordered by arrival time.
- Show name, phone number, date, time, party size, and reservation status.
- Show total, occupied, and available capacity for each service.
- Calculate capacity on the backend.
- Support manual refresh; real-time updates are not required.
- Allow manual reservation creation using the same backend validation and persistence rules as a telephone reservation.
- Staff should read back the details and obtain customer confirmation before submitting a manual reservation; the backend cannot verify that conversation.
- Manual reservations follow the same SMS eligibility policy, but the telephone journey takes priority for implementation and demonstration. Manual SMS wiring requires reviewed scope after the telephone notification flow is validated.

## Detailed business rules

The approved rules RN-01 to RN-08 and their acceptance criteria are maintained in [business-rules.md](business-rules.md). That document is the detailed reference when product scope and implementation choices need to be reconciled.

## Priority validation scenarios

1. A valid call with a contact number that can receive SMS leads to confirmation, persistence, a notification request, and dashboard visibility.
2. A full dinner service leads to an offer for lunch on the same date, then a request for another date if necessary.
3. An arrival time outside the permitted windows requires a new valid time.
4. Correcting date or party size triggers revalidation and a new confirmation summary.
5. Three invalid attempts for one field end the call without creating a reservation.
6. Two concurrent calls for the last places do not oversell capacity.
7. A persistence failure never results in a false reservation confirmation.
8. A Messages API failure keeps the reservation and records the notification failure.
9. A repeated webhook or confirmation does not create a duplicate reservation.

## Open work and follow-up

- The [Railway deployment guide](guides/railway-deployment.md) records the deployment and live verification from `main` for [#62](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/62).
- Manual SMS triggering and cancellation or modification of confirmed reservations require separately reviewed scope.
