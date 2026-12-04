# Spec: Add manual reservation creation to the dashboard

> Issue: [#29](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/29)
> Status: done in [PR #61](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/pull/61)
> Last updated: 2026-11-29

---

## Problem

Staff can eventually inspect reservations in the dashboard, but RN-07 also requires them to enter a manual reservation. The form needs the shared backend creation rules and clear feedback for validation and capacity errors.

## Proposed solution

Add an accessible form to the staff dashboard that submits the approved manual-creation API contract, reports the result, and refreshes the affected reservation and capacity view after a successful save.

## Scope

### In scope

- [ ] Capture first and last name, phone number, date, arrival time, and party size with labelled controls.
- [ ] Submit to the approved manual-creation endpoint and render field validation, insufficient-capacity, network, loading, and success states.
- [ ] Prevent duplicate submission while a request is pending and refresh the selected date after confirmed success.
- [ ] Follow approved design-system components and responsive, keyboard-accessible patterns.

### Out of scope

- [ ] Browser-side source-of-truth capacity calculation, business-duplicate rules, manual SMS eligibility control in this published issue, Voice flow, cancellation, or modification.
- [ ] New authentication, real-time updates, or speculative form fields.

## Acceptance criteria

- [ ] Given valid fictional details, when the API confirms creation, the form reports success and the selected-date dashboard reflects the reservation and updated backend capacity.
- [ ] Given invalid input, the user receives a clear field-level or form-level message and can correct it without losing unrelated entries.
- [ ] Given insufficient capacity, the form explains the rejection and does not claim a reservation was made.
- [ ] Given a network or server failure, the form gives a retry path and does not claim success.
- [ ] All controls and feedback work with keyboard navigation and remain usable at narrow widths.

## Business rules and decisions

- Business rules: [RN-01](../docs/business-rules.md#rn-01-capacity-by-service), [RN-03](../docs/business-rules.md#rn-03-reservation-arrival-windows), [RN-07](../docs/business-rules.md#rn-07-staff-dashboard-and-manual-reservations).
- Related ADRs: [ADR-002](../docs/adr/002-establish-initial-repository-layout.md).
- Mentor-approved presentation decisions: native date and time controls may follow the browser locale, provided API values use `YYYY-MM-DD` and 24-hour `HH:mm`. The "New reservation" action may remain beside the date and Refresh controls.
- RN-08 approves Spanish contact numbers and a shared SMS eligibility policy; adding the simple manual eligibility control and wiring its notification trigger requires reviewed follow-up scope after the telephone journey is validated.

## Technical design

### Backend

Consume the approved [manual creation contract](backend-05-manual-reservation-api.spec.md); do not change the backend in this issue.

### Frontend

Extend the staff dashboard using the established UI components. The form is collapsible and initially closed. Treat server validation and capacity results as authoritative. After confirmed success, select and reload the submitted date.

When the submitted date differs from the selected date, the date-change effect reloads it; when it is already selected, reload it directly. Ignore outdated dashboard responses when the selected date changes.

Network failures, server failures, and a 15-second timeout leave the save unconfirmed: staff are asked to check and refresh the dashboard before retrying. This reduces the risk of a duplicate but cannot guarantee one was not created.

### Data and migrations

No database change.

### Vonage integration

Not applicable.

## Security and data handling

Use fictional data only. Do not log names, phone numbers, or full API payloads in the browser. Do not persist form values in browser storage.

## Accessibility and UX

Use visible labels, required indicators, linked help/error text, visible focus, and text-based status messages. Manage focus after submission errors and success; announce asynchronous status changes appropriately. Verify WCAG 2.1 AA expectations in the controlled demo.

## Testing

### Automated

- [x] Run `npm run lint` and `npm run build`.
- [ ] Add focused tests only if frontend test tooling has been approved by then; do not add a test dependency in this issue.

Local lint and build passed. The first build stopped for a Next.js security warning; a retry passed. Next.js recommends an upgrade, but no dependency upgrade was made.

### Manual verification

- [x] Verify keyboard and narrow-viewport entry, pending/duplicate-submit behaviour, success, validation, insufficient capacity, and network failure with fictional data.
- [x] Verify a real `201` from the local backend and confirm the new reservation and updated capacity through the dashboard GET.

The author verified form interaction at 320 px and the pending state with keyboard and a screen reader. The open form and its controls were also checked for horizontal overflow at 320 px. The author reported a real local-backend `201` with fictional data, followed by a successful dashboard GET showing the new reservation and updated capacity; the different-date flow made one GET after the POST.

## Dependencies and environment

- [x] Dependencies [#9](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/9), [#10](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/10), [#11](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/11), and the manual-creation API [#28](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/28) are complete, as recorded in #29.
- [x] Coordinate the final placement and refresh behaviour with the dashboard data flow delivered by #11.

## Notes

This issue adds the manual form after the dashboard shell and API exist; it does not duplicate their scope.
