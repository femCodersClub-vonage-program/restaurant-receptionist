# Architecture

This is a high-level view of the agreed MVP architecture. It describes boundaries and responsibilities, not unverified Vonage API contracts or the final data model.

## Overview

```mermaid
flowchart LR
    Caller[Caller] --> Voice[Vonage Voice API]
    Voice -->|webhooks| Backend[Spring Boot backend]
    Backend --> Database[(PostgreSQL)]
    Backend -->|SMS request| Messages[Vonage Messages API]
    Messages -->|delivery-status webhooks| Backend
    Browser[Staff browser] --> Dashboard[Next.js dashboard and API proxy]
    Dashboard -->|Reservation API| Backend
```

## Responsibilities

| Component | Responsibility |
| --- | --- |
| Vonage Voice API | Receives the reservation call and exchanges call events with the backend. |
| Spring Boot backend | Applies reservation rules, validates capacity, persists confirmed reservations, receives webhooks, and requests notifications. |
| PostgreSQL | Stores the data required by the MVP, including reservations and notification status. The notification schema and states are defined in the [notification persistence spec](../specs/notifications-01-persistence.spec.md). |
| Vonage Messages API | Requests SMS confirmations after a reservation has been persisted. |
| Next.js dashboard | Displays capacity and reservations and supports manual creation. A Next.js rewrite forwards browser requests for `/api/reservations` to the backend configured by `BACKEND_URL`. |

## Security boundaries

- Vonage credentials, database credentials, and webhook validation configuration belong only in backend or local-environment configuration; they must never reach the browser or the repository.
- The dashboard must use the backend for reservation creation and capacity calculation. It must not reproduce or bypass business rules in the browser.
- Webhook payloads and delivery states must be verified against current official Vonage documentation before implementation.

## Confirmed technology choices

The agreed implementation stack is Java 21, Spring Boot, Maven, PostgreSQL, Spring Data JPA / Hibernate, Flyway, Next.js, Tailwind CSS, Lucide React, Docker, Docker Compose, and Testcontainers for integration tests. See [ADR-001](adr/001-initial-technology-stack.md) and [ADR-005](adr/005-pin-initial-runtime-and-tooling-versions.md).

## Development and CI flow

```mermaid
flowchart LR
    Developer[Contributor] -->|npm run dev| Frontend[Next.js development server]
    Developer -->|Spring Boot local profile| Backend[Spring Boot backend]
    Developer -->|docker compose up| Compose[Docker Compose]
    Compose --> Database[(PostgreSQL 17.11)]
    Backend --> Database

    PullRequest[Pull request] --> CI[GitHub Actions CI]
    CI --> BackendTests[Backend tests with Testcontainers]
    CI --> FrontendChecks[Frontend: npm ci, lint, build]
    BackendTests --> TestDatabase[(Isolated PostgreSQL container)]
```

For local development, Docker Compose provides the PostgreSQL service used by the backend's `local` profile. Backend integration tests use their own isolated PostgreSQL container through Testcontainers instead of the Docker Compose database.

The CI workflow runs backend and frontend checks on pull requests targeting `develop` or `main` and on pushes to either branch.

The MVP has no separate customer entity or business-duplicate restriction. Each reservation stores its contact details, and repeated events for one attempt remain idempotent under RN-05.

## Deployment and integration references

- [Vonage integration](vonage-integration.md) describes the implemented webhook verification. The [controlled demo runbook](guides/demo-runbook.md#verification-log) records the verified local call and SMS outcomes.
- The [Railway deployment guide](guides/railway-deployment.md) records the deployed setup and live verification for [#62](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/62).
