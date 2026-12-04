# Controlled demo runbook

Use this guide to demonstrate the fictional Restaurant Receptionist MVP from a local machine. For [issue #39](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/39), Gabriela completed the guide and ran the authorized local walkthrough on Windows, building on Joana's draft and verification notes. Anyone on the team can repeat the setup using a personal Vonage account.

The Voice, SMS request, status callback, and manual reservation implementations are available in `develop`. The [#38 integration tests](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/pull/65) exercise the combined flow with provider doubles. See the [verification log](#verification-log) for the observed local live results. Railway and real restaurant operations are outside this runbook.

## 1. Prepare the local environment

1. Use a local demo database with fictional data. Follow the [local setup guide](../setup.md) for Java, Docker, Node.js, the root `.env`, and the platform-specific startup commands.
2. Start PostgreSQL with `docker compose up -d` from the repository root and check `docker compose ps`. Start the backend with the `local` profile and start the frontend with `npm run dev` from `frontend/`. Check that Flyway applies the current migrations on a fresh demo database. The default ports are 8080 for the backend and 3000 for the dashboard.
3. Open `http://localhost:3000/dashboard`. Select an unused future date in Europe/Madrid and check that Lunch and Dinner each show 30 available places. Reserve a second unused date for the capacity scenario.

For a dashboard-only rehearsal, leave `VONAGE_WEBHOOKS_ENABLED` and `VONAGE_MESSAGES_ENABLED` set to `false`. You can do the manual reservation check without a tunnel or Vonage credentials.

## 2. Configure Vonage for the authorized live session

Use your personal Vonage account. Have a Voice-capable number, a permitted SMS sender, enough credit for the session, and a consenting test phone that can receive SMS. Use fictional reservation details. Keep credentials and test contact details out of Git, logs, screenshots, and the public demo.

1. Prepare or reuse an application with Voice and Messages enabled in your own account. Link your Voice-capable number for incoming calls. The merged backend uses one `VONAGE_APPLICATION_ID` for webhook verification and outbound SMS. Use that application for both capabilities in this walkthrough and verify the setup during the live run.
2. In a separate terminal, run `ngrok http 8080` for the default backend port. Copy the current HTTPS forwarding URL. Set `VOICE_CALLBACK_BASE_URL` to that base URL without a trailing slash. If the tunnel URL changes, update the callbacks and restart the backend with the new base URL. [Vonage's ngrok guide](https://developer.vonage.com/en/getting-started/tools/ngrok)
3. Configure the application callbacks using that base URL:

   | Dashboard setting | Method | Path |
   | --- | --- | --- |
   | Voice Answer URL | POST | `/api/webhooks/vonage/voice/answer` |
   | Voice Event URL | POST | `/api/webhooks/vonage/voice/event` |
   | Messages Status URL (v1) | POST | `/api/webhooks/vonage/messages/status` |

   The backend generates the Voice input callback in its call instructions. This walkthrough uses the Messages status callback for outbound SMS and does not exercise inbound SMS. Use signed callbacks as described in the [Vonage integration guide](../vonage-integration.md).
4. Set `VONAGE_WEBHOOKS_ENABLED=true` and supply `VONAGE_API_KEY`, `VONAGE_SIGNATURE_SECRET`, and `VONAGE_APPLICATION_ID`. For the SMS leg, set `VONAGE_MESSAGES_ENABLED=true`, supply `VONAGE_SMS_FROM`, and set `VONAGE_PRIVATE_KEY_PATH` to the location of the application's private key outside the repository. Load the settings into the backend terminal and restart the backend. See [Voice setup](../setup.md#configure-optional-inbound-vonage-voice-webhooks) and [Messages setup](../setup.md#configure-optional-outbound-vonage-messages).
5. Confirm that the tunnel forwards to the running backend and the dashboard still responds before making the first call. Keep the tunnel open only for the authorized session. Press **Ctrl+C** in the ngrok terminal when you finish.

Voice callbacks return HTTP 503 with webhook verification disabled. With outbound Messages disabled, an eligible booking does not send an SMS. Record which settings were enabled without recording their values.

During the Windows walkthrough, the Dashboard rejected the Voice region field. The Messages application saved successfully, and adding Voice to that same application through the Vonage CLI succeeded when the region field was omitted. Keep the saved Application ID and its key pair when adding a capability. See [Vonage CLI application management](https://developer.vonage.com/en/application/vonage-cli).

## 3. Follow the demo script

### Confirm a telephone reservation and verify the SMS

1. On the first unused future date, call the linked Vonage number. Listen for the Spanish greeting and provide fictional details for a dinner reservation for two at 21:00. Give the consenting test contact when asked and confirm that it can receive SMS.
2. Listen to the readback and confirm it. If demonstrating a correction, change one field, listen to the revised readback, and confirm the revised details.
3. Select that date in the local dashboard and press **Refresh**. Check that the confirmed booking appears under Dinner and that dinner capacity reflects the confirmed party size. For an unchanged party of two, expect 28 remaining places. Never publish a dashboard image containing the test contact.
4. Check whether the SMS actually arrives on the consenting phone. If available, check the stored notification outcome separately. Use the reservation ID from the local read API. Keep the read response local because it contains contact data.

To inspect the stored outcome, run this read-only query from the repository root. Replace the three placeholders using your local database settings and the reservation ID. This command remains pending live verification.

```text
docker compose exec postgres psql -U POSTGRES_USER -d POSTGRES_DB -c "SELECT reservation_id, status, failure_reason FROM reservation_notifications WHERE reservation_id = 'RESERVATION_ID';"
```

Record whether the request was accepted, failed, or had an unknown outcome, whether the handset received the SMS, and whether a delivery callback was observed. An accepted request alone does not confirm delivery. If the callback is missing, record its status as unverified. If a send outcome is unknown, avoid resending. A notification failure leaves the confirmed booking in place. [Messages API reference](https://developer.vonage.com/en/api/messages)

### Demonstrate the same-date alternative

1. On the second unused date, use **New reservation** to fill Dinner with a fictional party of 30 at 21:00. Check that Lunch remains available.
2. Call and request dinner for two on that date. Expect the system to offer Lunch on the same date. Accept it, provide a valid lunch time such as 14:00, finish capture, and confirm the readback. For this scenario, say that the contact cannot receive SMS to avoid an additional send.
3. Refresh the dashboard and check that the new booking appears under Lunch and that Dinner remains full. For a contact that cannot receive SMS, the stored notification outcome should be `NOT_REQUESTED_CANNOT_RECEIVE`.

### Demonstrate manual creation and the capacity limit

On an unused date, create a fictional lunch booking for two at 14:00 via **New reservation**. Use the fictional contact from the repository examples. Check that it appears under Lunch, that 28 places remain, and that it survives **Refresh**. Try another lunch booking for 29 at 14:30 on that same date. The form should reject it and the available capacity should stay at 28. Gabriela verified the save, refresh, and rejection locally on Windows with Vonage disabled.

## 4. Recover and reset for another run

- If the call ends before confirmation, check the selected date before retrying. If a reservation was saved, continue from the dashboard and notification checks using that reservation. This avoids creating a second booking to replace an outcome that merely looked incomplete.
- If the dashboard looks stale, refresh and check the date. If the tunnel changed, update the callback URLs and backend base URL before retrying.
- To reset the demo scenarios, record the redacted outcomes and choose new empty future dates. Existing reservations, Voice sessions, and notification evidence stay intact. Verify both services are empty before starting over. A full database reset is only appropriate for a disposable database reserved for this demo after evidence has been saved. The reservation can be referenced by both Voice sessions and notifications.
- At the end, stop the tunnel. Keep the evidence to scenario, environment, expected and observed result, and safe identifiers or status codes as needed.

## Verification log

| Check | Evidence | Status |
| --- | --- | --- |
| Local startup and reads | Joana observed PostgreSQL healthy on Windows, a backend API response of 200, V1 applied, and matching reservation JSON through the frontend proxy. | Verified for that run. Fresh startup with the current schema remains part of the walkthrough. |
| Manual API and capacity | Joana recorded fictional Lunch and Dinner requests returning 201, expected read capacity of 2 occupied for Lunch and 4 for Dinner, and a 409 rejection with 26 dinner places available and no new booking. | Verified on Windows for that run. |
| Manual dashboard form | Gabriela created a fictional lunch booking for two, saw it after refresh, and observed the rejection of a second booking for 29. | Verified on Windows with Vonage disabled. |
| Spanish Voice proof | The separate [#51 harness](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/51) played a fixed Spanish prompt and received speech callbacks. The harness did not record transcripts or exercise this application's full flow. | Verified within that scope only. |
| Integrated automated coverage | [#38](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/pull/65) checks simulated call confirmation, dashboard data, capacity, SMS outcomes, three invalid arrival times, and three silent confirmation attempts. | Verified with provider doubles. Invalid or silent input exhaustion was not repeated in Gabriela's live walkthrough. |
| Live telephone reservation and delivery | On 2026-12-04, Gabriela confirmed a dinner booking for two. The dashboard displayed it with 28 places available. The handset received the SMS during the call, and a read-only PostgreSQL check found `DELIVERED` with a provider message ID. The caller deliberately accepted a misrecognised name in the readback to complete the delivery check. | Verified locally on Windows with live Vonage. |
| Live same-date alternative and SMS skipped | In the second call, Gabriela accepted the lunch alternative, corrected a name field and confirmed the booking. The dashboard showed two guests and 28 places available for Lunch. PostgreSQL recorded `NOT_REQUESTED_CANNOT_RECEIVE` with no provider message ID. The second scenario used a different date and preserved the first reservation and notification. | Verified locally on Windows with live Vonage. |
| macOS startup and walkthrough | The setup guide provides macOS commands. | Pending verification for this runbook. |

The verification log records the completed Windows walkthrough, including the use of a fresh date to preserve the first run's evidence. The exact example query above and a macOS walkthrough remain unverified. Invalid and silent input exhaustion were covered by automated tests and were not repeated during the live walkthrough.
