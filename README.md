# Restaurant Receptionist

[![CI on develop](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/actions/workflows/ci.yml/badge.svg?branch=develop)](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/actions/workflows/ci.yml?query=branch%3Adevelop)
[![Vonage Voice API](https://img.shields.io/badge/Vonage-Voice%20API-24292f)](docs/vonage-integration.md)
[![Vonage Messages API for SMS](https://img.shields.io/badge/Vonage-Messages%20API%20%28SMS%29-24292f)](docs/vonage-integration.md)
[![License: MIT](https://img.shields.io/badge/License-MIT-3b6ea5)](LICENSE)

Restaurant Receptionist is a Spanish-language telephone receptionist for a fictional restaurant. It takes reservation calls, checks availability, and sends SMS confirmations when eligible. Staff can view and add reservations in a web dashboard. The project was developed as a FemCoders Club pilot in collaboration with Vonage.

## Problem

During peak service hours, restaurant staff may be unable to answer incoming calls. Each missed call can become a missed reservation and lost revenue.

The same problem can occur before opening hours, when staff may be preparing the restaurant, cleaning, preparing food, or completing operational tasks and cannot answer the phone.

## MVP scope

- **Telephone reservations:** Vonage Voice guides the caller through the booking, reads the details back in Spanish, and asks for explicit confirmation before saving.
- **Capacity:** Lunch and dinner each have 30 places per date. If the requested service is full, the flow can offer the other service on the same day. Concurrent bookings share the same capacity checks, and repeated events for one attempt do not create duplicate reservations.
- **SMS confirmation:** Vonage Messages requests an SMS for eligible telephone bookings after they are saved. An ineligible number or SMS failure does not cancel the reservation.
- **Staff dashboard:** View bookings and capacity by date and service. Create manual reservations using the same backend validation and capacity rules as telephone bookings.

The MVP excludes conversational AI, table allocation, multiple restaurants, RCS, Verify/Silent Authentication, and real customer data.

## Technology stack

| Area | Technology and initial version |
| --- | --- |
| Backend | Java 21, Spring Boot 4.1.2, Maven Wrapper |
| Data | PostgreSQL 17.11, Spring Data JPA / Hibernate, Flyway |
| Frontend | Node.js 22 LTS, npm 10, Next.js 16.4.4, Tailwind CSS, Lucide React |
| Local environment | Docker, Docker Compose |
| Testing | Testcontainers for integration tests |
| Communications | Vonage Voice API and Vonage Messages API (SMS) |

Framework-managed library versions, API contracts, deployment and CI configuration are recorded as they are approved. See [ADR-005](docs/adr/005-pin-initial-runtime-and-tooling-versions.md) for the initial version policy.

## Demo and validation

The MVP has been verified locally with live Vonage calls. The walkthrough confirmed a telephone booking, its appearance in the dashboard, and SMS delivery. A second call confirmed the same-date alternative and verified that no SMS was requested when the caller said the contact could not receive one. The automated integration suite uses PostgreSQL with Testcontainers and Vonage test doubles.

- [Final demo video (English subtitles)](docs/demo/restaurant-receptionist-final-demo-en.mp4) — project introduction, team presentations, reservation scenarios, and acknowledgements. Phone numbers are redacted for privacy.
- [Controlled demo runbook](docs/guides/demo-runbook.md) — setup, walkthrough, and verification log.
- [Railway demo](https://frontend-production-0ec90691.up.railway.app/) — a live call confirmed a booking in the deployed dashboard and sent an SMS. See the [Railway deployment guide](docs/guides/railway-deployment.md) for setup and validation. Use fictional reservation data in the public demo.

## Run locally

```bash
git clone https://github.com/femCodersClub-vonage-program/restaurant-receptionist.git
cd restaurant-receptionist
```

Follow the verified [local development setup guide](docs/setup.md) to configure PostgreSQL, run the backend and frontend, and execute the checks.

## Contributing

Read [CONTRIBUTING.md](CONTRIBUTING.md) before contributing. Contributors work from approved issues, create branches from `develop`, and open pull requests to `develop`.

## Documentation

- [MVP specification](docs/mvp-specification.md)
- [Business rules](docs/business-rules.md)
- [Architecture](docs/architecture.md)
- [Design system](docs/design-system.md)
- [Vonage integration](docs/vonage-integration.md)
- [Local development setup](docs/setup.md)
- [Security policy](SECURITY.md)
- [Documentation index](docs/README.md)
- [Pull request review profiles](.agents/README.md)
- [AI agent instructions](AGENTS.md)

## Team

| Name | Role | GitHub | LinkedIn |
| --- | --- | --- | --- |
| Gabriela Bustamante | Project mentor and tech lead | [GabyB73](https://github.com/GabyB73) | [LinkedIn](https://www.linkedin.com/in/gabriela-bustamante-) |
| Andrea Ros | Participant | [androsrivas](https://github.com/androsrivas) | [LinkedIn](https://www.linkedin.com/in/androsrivas) |
| Inés Salvans | Participant | [isalvama](https://github.com/isalvama) | [LinkedIn](https://www.linkedin.com/in/ines-salvans-marsal) |
| Joana Jane Fernandez | Participant | [JoneJoana](https://github.com/JoneJoana) | [LinkedIn](https://www.linkedin.com/in/joanajanefernandez/es) |

## License

This project is licensed under the [MIT License](LICENSE).
