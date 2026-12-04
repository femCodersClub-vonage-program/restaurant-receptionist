# Local development setup

This guide covers the local setup for Restaurant Receptionist. Basic startup commands were verified on Windows 11 and macOS Sequoia. The complete live Vonage walkthrough was verified on Windows only; see the [demo runbook](guides/demo-runbook.md#verification-log). The team has not verified the local Linux setup.

The project has two independently runnable applications:

- `backend/`: Spring Boot API, Java 21, Maven Wrapper, Flyway, and PostgreSQL-backed integration tests.
- `frontend/`: Next.js dashboard, TypeScript, Tailwind CSS, and npm.

## Prerequisites

Install the following before starting:

| Tool | Required version |
| --- | --- |
| Git | A current supported version |
| Java | 21 LTS |
| Docker Desktop and Docker Compose | Docker Compose v2-compatible installation |
| Node.js | 22 LTS |
| npm | 10 |

Verify the installation:

```powershell
java --version
node --version
npm --version
docker --version
docker compose version
docker info
```

The backend uses Maven Wrapper, so a separately installed Maven version is not required to run the project commands.

## Clone the repository

**Windows (PowerShell):**
```powershell
git clone https://github.com/femCodersClub-vonage-program/restaurant-receptionist.git
Set-Location restaurant-receptionist
```

**macOS (Terminal):**
```bash
git clone https://github.com/femCodersClub-vonage-program/restaurant-receptionist.git
cd restaurant-receptionist
```

## Configure local PostgreSQL

Copy the committed example file. The resulting `.env` file is ignored by Git and must never be committed or shared.

**Windows (PowerShell):**
```powershell
Copy-Item -LiteralPath '.\.env.example' -Destination '.\.env'
```

**macOS (Terminal):**
```bash
cp .env.example .env
```

Open `.env` and replace only `POSTGRES_PASSWORD` with a local-only password. Do not use a production credential or put real personal data in this file.

The commands for both PowerShell (Windows) and Terminal (macOS) provided in this guide treat the `.env` file as a series of simple `KEY=value` pairs. When following the instructions for either PowerShell (Windows) or Terminal (macOS), the `POSTGRES_PASSWORD` must be a string containing no quotation marks, no spaces, and none of the following characters: `#`, `$`, backticks, `!`, `;`, `&`, or `|`. Since the loader on macOS uses the `source` command, these special shell characters could otherwise be expanded or interpreted by the terminal. Therefore, to ensure consistency, use this same restricted format for the password in Docker Compose, as well as in the instructions for PowerShell (Windows) and Terminal (macOS).

The default `POSTGRES_PORT` is `5432`. If that port is already used by a local PostgreSQL installation or another service, choose an available port such as `5433`. The same value is used by Docker Compose and the backend local profile.

Start PostgreSQL:

**For both Windows and macOS**:
```powershell
docker compose config --quiet
docker compose up -d
docker compose ps
```

Wait until the `postgres` service status is `healthy` before starting the backend. To stop the local service while retaining its data volume:

**For both Windows and macOS:**
```powershell
docker compose down
```

PostgreSQL applies `POSTGRES_DB`, `POSTGRES_USER`, and `POSTGRES_PASSWORD` only when it initializes an empty volume. Changing those values later does not update an existing database. Recreating the volume with `docker compose down -v` applies new initialization values, but permanently deletes all local database data; use it only when that deletion is intended.

## Configure optional outbound Vonage Messages

The mentor has approved the Messages v1 request, JWT authentication, and the SMS copy and formats recorded in the [notification spec](../specs/notifications-01-persistence.spec.md#sms-request-after-confirmation). Outbound SMS remains disabled by default; only enable local live sends for an authorized controlled test with your own Vonage application and sender configured:

```text
VONAGE_MESSAGES_ENABLED=false
VONAGE_APPLICATION_ID=<your application id>
VONAGE_PRIVATE_KEY_PATH=<local path to your private key>
VONAGE_SMS_FROM=<sender enabled for your account>
```

Keep the private key outside the repository. Do not copy its contents into `.env`, source files, or logs. `VONAGE_APPLICATION_ID` is also used by optional webhook verification. When outbound Messages is disabled, eligible SMS requests are skipped without creating `PENDING`, a notification record, or a provider request. The app still records the distinct no-request reason when the contact cannot receive SMS or its capability is unknown. Automated tests use doubles and do not send SMS.

## Configure optional inbound Vonage Voice webhooks

The guided telephone journey exposes three Voice webhooks on the backend:

- `POST /api/webhooks/vonage/voice/answer` — returns the greeting and first question NCCO.
- `POST /api/webhooks/vonage/voice/event` — receives call-status events.
- `POST /api/webhooks/vonage/voice/input/{turnId}` — receives the speech-input result.

Vonage must reach these URLs, so local development requires a public HTTPS tunnel (for example `ngrok` or `cloudflared`) forwarding to the backend at `http://localhost:8080`. Set the tunnel's base URL:

```text
VOICE_CALLBACK_BASE_URL=<your public tunnel base URL, without a trailing slash>
```

The backend appends the input path when building the NCCO input callback, so the `input` URL is generated automatically. In the Vonage application dashboard, configure the `answer` and `event` webhook URLs as `POST` to `<VOICE_CALLBACK_BASE_URL>/api/webhooks/vonage/voice/answer` and `<VOICE_CALLBACK_BASE_URL>/api/webhooks/vonage/voice/event`.

For an authorized live call, set `VONAGE_WEBHOOKS_ENABLED=true` and supply `VONAGE_API_KEY`, `VONAGE_SIGNATURE_SECRET`, and `VONAGE_APPLICATION_ID` for the Vonage account and application used in the test. Restart the backend with those settings loaded. With the default value of `false`, the Voice webhook endpoints return HTTP 503. Automated tests use doubles and do not place live calls.

## Run the backend locally

Docker Compose reads `.env` automatically. A Spring Boot process started directly from a shell or terminal does not, so load the variables into the current shell/terminal session first:

**Windows (PowerShell):**
```powershell
Get-Content -LiteralPath '.\.env' |
  Where-Object { $_.Trim() -and -not $_.Trim().StartsWith('#') } |
  ForEach-Object {
    $name, $value = $_ -split '=', 2
    [Environment]::SetEnvironmentVariable($name.Trim(), $value.Trim(), 'Process')
  }

$env:SPRING_PROFILES_ACTIVE = 'local'
```

**macOS (Terminal):**
```bash
set -a
source ./.env
set +a
export SPRING_PROFILES_ACTIVE='local'
```

Then start the backend:

**Windows (PowerShell):**
```powershell
Set-Location .\backend
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```

**macOS (Terminal):**
```bash
cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

The backend starts at `http://localhost:8080`. The generated API documentation is available at:

- OpenAPI JSON: `http://localhost:8080/v3/api-docs`
- Swagger UI: `http://localhost:8080/swagger-ui/index.html`

The documentation endpoints are enabled by the `local` profile only. The document reflects the backend controllers that are implemented. It currently provides the documentation foundation and will expand as product endpoints are added; it is not a complete product API contract yet. Stop the process with `Ctrl+C` on both Windows and macOS.

The environment-loading commands must be repeated in every new PowerShell or macOS Terminal session before starting the backend with the `local` profile. The variables are available only for the current shell/terminal session.

## Run backend tests

From `backend/`, run:

**Windows (PowerShell):**
```powershell
.\mvnw.cmd test
```

**macOS (Terminal):**
```bash
./mvnw test
```

The integration test uses Testcontainers and a separate PostgreSQL container. It does not use the PostgreSQL instance started by Docker Compose, but Docker Desktop must be running.

## Run the frontend locally

From the repository root, install locked dependencies and start Next.js:

**Windows (PowerShell):**
```powershell
Set-Location .\frontend
npm ci
npm run dev
```

**macOS (Terminal):**
```bash
cd frontend/
npm ci
npm run dev
```

Open `http://localhost:3000`. Stop the development server with `Ctrl+C`.

### Backend URL for API requests

The dashboard reaches the backend through a Next.js rewrite that proxies `/api/reservations` to the backend. The proxy target is the optional `BACKEND_URL` environment variable and defaults to `http://localhost:8080`. It is a server-side, non-secret value; never include credentials in it.

Set `BACKEND_URL` only when the local backend runs on a different URL, for example another port. Set it in the same shell or terminal session before starting the frontend:

**Windows (PowerShell):**
```powershell
$env:BACKEND_URL = 'http://localhost:9090'
npm run dev
```

**macOS (Terminal):**
```bash
BACKEND_URL='http://localhost:9090' npm run dev
```

Restart the frontend development server after changing `BACKEND_URL` so the rewrite uses the new value.

Validate the frontend before opening a pull request:

**For both Windows and macOS:**
```powershell
npm run lint
npm run build
```

### Verify reservation display in the local dashboard

The backend integration tests check the reservation data and capacity returned to the dashboard. Use an isolated local database to check how those results appear in the browser:

1. Select an unused future date. Confirm that lunch and dinner display their empty states and each has 30 places available.
2. Use the dashboard form to create a fictional lunch booking for two guests. Check that the selected date shows the confirmed booking, with two places occupied and 28 available for lunch. Dinner should still show 30 available. Refresh and check that the booking remains visible.
3. Attempt a second lunch booking for 29 guests. Check that the form reports insufficient capacity, the rejected booking does not appear and the available capacity stays at 28.
4. For a separate, controlled Vonage check, configure the [Voice webhooks and signature verification](#configure-optional-inbound-vonage-voice-webhooks), including `VONAGE_WEBHOOKS_ENABLED=true`. To verify SMS delivery during an authorized test, configure the [outbound Messages settings](#configure-optional-outbound-vonage-messages) and set `VONAGE_MESSAGES_ENABLED=true`. With the default value of `false` for Messages, the backend skips the send and no SMS is expected. Restart the backend with the selected settings before calling. Confirm a dinner reservation for two on the same date, confirm that the consenting tester's contact number can receive SMS, and refresh the dashboard. Check that the booking appears under dinner with 28 places available and, if sending is enabled, verify receipt on the tester's phone. Keep the contact number and any screenshots containing it out of the repository and public demo.

## Environment and security notes

- The root `.env` configures Docker Compose. It is not automatically read by Spring Boot when the backend runs directly from PowerShell or macOS Terminal. Therefore, the environment variables must be loaded again in each new shell or terminal session before starting the backend.
- Do not create a frontend environment file until the frontend has an approved API configuration requirement. Frontend environment files must never contain database, Vonage, or backend secrets.
- Do not run `npm audit fix` or upgrade dependencies automatically. Review and approve dependency changes through an issue and pull request.
- Do not commit `.env`, credentials, tokens, private keys, phone numbers, or real personal data. See the [Security Policy](../SECURITY.md).

## Verified commands

The following initial checks have been completed on Windows 11 and on macOS Sequoia 15.6.1:

- Backend integration test: `.\mvnw.cmd test` (PowerShell) or `./mvnw test` (Terminal)
- Backend local startup against Docker Compose PostgreSQL 17.11
- Frontend lint: `npm run lint`
- Frontend production build: `npm run build`
- Frontend development server: `npm run dev` at `http://localhost:3000`
