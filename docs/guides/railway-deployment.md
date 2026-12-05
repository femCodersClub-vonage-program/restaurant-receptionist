# Railway demo deployment

This guide records the deployed setup and live checks for [#62](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/62). For the local setup, follow the [demo runbook](demo-runbook.md).

## Deploy the three services

1. In one Railway environment, provision PostgreSQL and connect two services to this GitHub repository. Set the branch to `main` for both application services. Use `/backend` and `/frontend` as their respective root directories. Keep PostgreSQL on Railway's private network.
2. For the backend, set `RAILPACK_JDK_VERSION=21`, `PORT=8080`, and `SERVER_PORT=8080`. Use `SPRING_DATASOURCE_URL` with a JDBC URL targeting the PostgreSQL service's private host, port, and database name. Set `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD` using references to that service. Set `SPRING_FLYWAY_ENABLED=true` and `SPRING_JPA_HIBERNATE_DDL_AUTO=validate`.
3. Give the frontend a public domain, set `RAILPACK_NODE_VERSION=22`, and point its server-side `BACKEND_URL` to the backend's private HTTP URL with port `8080`. The Next.js rewrite forwards dashboard requests to the backend. Give the backend a public HTTPS domain targeting `8080` for Vonage callbacks. See [Railway service domains](https://docs.railway.com/networking/domains/working-with-domains).
4. Deploy and confirm that the backend starts and Flyway applies or validates the existing migrations. Open the public frontend and refresh a future date in the dashboard. The backend's `/` route returns `404`; verify the application through the frontend.

## Configure Vonage

Use the Vonage application associated with the configured credentials. Link the Voice-capable number to that application and enable signed Voice webhooks. Set these **backend service** variables in Railway.

| Variable | Value or source |
| --- | --- |
| `VOICE_CALLBACK_BASE_URL` | Backend's public HTTPS base URL without a trailing slash. |
| `VONAGE_APPLICATION_ID` | ID of the Vonage application used for Voice and Messages. |
| `VONAGE_API_KEY` | API key associated with that application. |
| `VONAGE_SIGNATURE_SECRET` | Signature secret for signed callbacks. |
| `VONAGE_SMS_FROM` | Approved outbound SMS sender. |
| `VONAGE_PRIVATE_KEY_PEM` | Complete multiline private key for the application. Store as a secret in Railway. |
| `VONAGE_PRIVATE_KEY_PATH` | `/tmp/vonage-private.key` in the running container. |
| `VONAGE_WEBHOOKS_ENABLED` | `true` for the live Voice and status callbacks. |
| `VONAGE_MESSAGES_ENABLED` | `true` for an authorized SMS test. |

In **backend → Settings → Deploy → Custom Start Command**, set the command below. It writes the key with restricted permissions and starts the JAR verified in the deployed Railpack image. Recheck the JAR path if the artifact name changes. Railway runs the Railpack start command in a shell. [Railway start command](https://docs.railway.com/deployments/start-command)

```sh
set -eu; : "${VONAGE_PRIVATE_KEY_PEM:?Missing VONAGE_PRIVATE_KEY_PEM}"; : "${VONAGE_PRIVATE_KEY_PATH:?Missing VONAGE_PRIVATE_KEY_PATH}"; (umask 077; printf '%s\n' "$VONAGE_PRIVATE_KEY_PEM" > "$VONAGE_PRIVATE_KEY_PATH"); unset VONAGE_PRIVATE_KEY_PEM; exec java -jar /app/target/backend-0.0.1-SNAPSHOT.jar
```

In the Vonage application, append these paths to the public backend base URL. Use `POST` for each webhook and version `v1` for Messages.

| Vonage field | Path |
| --- | --- |
| Voice Answer URL | `/api/webhooks/vonage/voice/answer` |
| Voice Event URL | `/api/webhooks/vonage/voice/event` |
| Messages Status URL | `/api/webhooks/vonage/messages/status` |

The backend generates the speech-input callback URL during the call. The Messages Inbound URL was required by the dashboard, so the demo used `/unused-inbound` on the same backend domain as a placeholder. Receiving SMS is outside the demo scope. The placeholder returns `404` and Vonage may retry if it receives an inbound message. [Vonage Messages API reference](https://developer.vonage.com/en/api/messages)

Apply the staged variables in Railway and wait for the backend to return online before calling. For `401` on a webhook, check signed callbacks and the matching signature secret. For `503`, check that webhook verification is enabled and that signed requests reach the backend. If the backend fails at startup, check the key variable names, file path, and JAR path in the deployment logs. Keep credentials and webhook payloads out of shared logs and screenshots.

## Live validation

The demo ran on `main` with all three services online. Flyway applied migrations V4 and V5. A manual booking persisted and was visible after refresh. A Voice-only call confirmed dinner for two and left 28 places available. The receptionist mistranscribed a surname during that call. During the demo, listen to the readback and correct any mismatch before confirming.

With SMS enabled, a second call confirmed dinner for four at 21:00, leaving 26 places available. The confirmation reached the consenting test handset with the correct booking details. Railway's HTTP logs showed two `200` responses on the Messages status endpoint. The application logs recorded `SUBMITTED` and `DELIVERED` as applied to the same notification. [Vonage Messages status callbacks](https://developer.vonage.com/en/messages/concepts/messages-status-callbacks)

The dashboard displays booking phone numbers. Use fictional contacts for public reservations, remove any personal test contact after a controlled run, and redact it from any recording or screenshot. Keep the validation record free of contact details and credentials.
