# Relentless

Relentless is a personal AI health coach for Android. It logs food, training and body measurements with minimal effort, keeps exact numbers, and coaches according to context you configure. The AI is Claude (Anthropic).

| | |
|---|---|
| Mobile | Flutter |
| Backend | Java 25, Spring Boot 4, Maven |
| Data | PostgreSQL (Neon, Sydney) |
| Hosting | Google Cloud Run (Sydney) |
| AI | Claude via the Anthropic Java SDK |
| Workflow | GitHub Flow: feature branches, pull requests, CI on every change |

## Documents

- [Specification](docs/SPEC.md): what we're building and how
- [Setup guide](docs/SETUP.md): the manual steps for accounts, keys and the phone
- [Backend](backend/README.md): running, testing and deploying the API
- [App](mobile/README.md): running and testing the Flutter app
- [Evals](evals/README.md): the AI evaluation set, run on demand before changing prompts or models

## Status

Updated 30 Nov 2026. Milestones are defined in [SPEC §13](docs/SPEC.md).

| Milestone | Status |
|---|---|
| M0 Spec | Done |
| M1 Design | Done: Midnight Glass design system, splash, tour and app icon |
| M2 Foundations | Done: CI/CD, Cloud Run and Neon, auth, consent, settings, audit and privacy, the Flutter shell and the Health Connect probe |
| M3 Your coach | Done: context sections and editor, versions, coverage checklists, the guided interview, upload and derived targets (#93) |
| M4 Logging | Done: entries, changesets with undo and revert, the AI core, log screens, voice, photo, back-fill and imports (#89) |
| M5 Device data | Done: Health Connect sync, daily summaries and device overrides (#92) |
| M6 Engine and trends | Done: trend weight, Estimated BMR, energy balance, stats, Show the working, calculation profiles and the Trends screens (#96) |
| M7 Training | Done: exercise library, blocks, live sessions, reports and offline start (#95) |
| M8 Coaching | Done: briefing, reviews, Ask, context proposals, evals and the Coach screens (#94) |
| Integration pass | Done: every seam between milestones wired (#99–#105). The seams left for later are listed in [integration-pass.md](docs/history/integration-pass.md) § Deferred. |
| M9 Polish | Reminders, nightly encrypted backup and the app icon merged. Offline mode, accessibility, performance and the security review are next. |

The phone build is published as `relentless.apk` on the `latest-android` pre-release (see [SETUP.md](docs/SETUP.md)). It's rebuilt from `main` whenever the app changes.

The milestones were built in parallel against stubs for each other's pieces. The integration pass replaced them with the real features; [docs/history/integration-pass.md](docs/history/integration-pass.md) lists what was wired and what was deferred, and why.
