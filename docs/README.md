# Project documentation

This directory contains approved project documentation that should remain useful to contributors and reviewers.

## Available documents

- [Final demo video (English subtitles)](demo/restaurant-receptionist-final-demo-en.mp4): project presentation and reservation scenarios with phone numbers redacted.
- [MVP specification](mvp-specification.md): product scope, constraints, and priority scenarios.
- [Business rules](business-rules.md): approved reservation rules and acceptance criteria.
- [Architecture](architecture.md): high-level components, boundaries, and confirmed technical decisions.
- [Design system](design-system.md): approved Clean UI tokens, reusable components, and accessibility baseline.
- [Vonage integration](vonage-integration.md): the implemented Voice and Messages integration and signed webhook configuration.
- [Local development setup](setup.md): verified local prerequisites, environment configuration, and run and validation commands.
- [Controlled demo runbook](guides/demo-runbook.md): local demo setup, walkthrough, and verification log.
- [Vonage contract research](../specs/vonage-01-contract-verification.spec.md): documented provider contracts, observed behavior, and limitations.
- [Reservation persistence](../specs/data-01-initial-reservation-persistence.spec.md) and [notification persistence](../specs/notifications-01-persistence.spec.md): data models, status handling, and related decisions.
- [Vonage developer tooling setup](guides/vonage-developer-tooling.md): configure the Vonage MCP server and CLI locally with personal credentials.
- [Project coordination workflow](coordination-workflow.md): pull request event handling, issue creation, assignments, and mentor reporting.
- [Team guides](guides/README.md): practical, approved procedures for recurring team work.
- [Architecture decision records](adr/README.md): significant technical decisions and their consequences.
- [Specification template](../specs/_template.spec.md): the starting point for a feature spec that may support several approved issues.
- [Pull request review profiles](../.agents/README.md): read-only review guidance for documentation, UI/UX, accessibility, and design-system changes.

## Deployment documentation

The [Railway deployment guide](guides/railway-deployment.md) records the configuration and live validation for [#62](https://github.com/femCodersClub-vonage-program/restaurant-receptionist/issues/62). The local runbook records the separate verification performed on Windows.
