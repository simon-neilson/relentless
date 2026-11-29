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
| M1 Design | Done: Midnight Glass design system, splash and tour. The app icon is merged; some screens are still to design (DESIGN.md §8). |
| M2 Foundations | Done: CI/CD, Cloud Run and Neon, auth, consent, settings, audit and privacy, the Flutter shell and the Health Connect probe |
| M3 Your coach | Context sections, editor, versions, history and coverage checklists merged. Derived targets, the guided interview, upload and their screens are in review (#47, #56, #60, #67, #74). |
| M4 Logging | Entries, changesets with undo and revert, and overrides and drafts merged. The AI core, assistant tools, log screens, voice, photo, back-fill and imports are in review (#43, #46, #51 and #55, plus #63–#87). |
| M5 Device data | Health Connect sync (backend and app), daily summaries and device overrides are in review (#31, #48, #53, #75) |
| M6 Engine and trends | Trend weight, Estimated BMR and energy balance merged. Stats, Show the working, calculation profiles and the Trends screens are in review (#33, #35, #37, #49, #52, #76). |
| M7 Training | Exercise library merged. Blocks, live sessions, reports, the mobile builder and live session screens are in review (#34, #38, #50, #58, #65, #80, #81). |
| M8 Coaching | AI budget and usage merged. Briefing, reviews, coach screens, context proposals, evals and the usage screen are in review (#36, #40, #54, #59, #62, #64, #70). |
| M9 Polish | Morning and evening reminders, nightly encrypted backup and the app icon merged. Reminder triggers are in review (#61). |

The phone build is published as `relentless.apk` on the `latest-android` pre-release (see [SETUP.md](docs/SETUP.md)). It's rebuilt from `main` whenever the app changes.

The milestones were built in parallel against stubs for each other's pieces. The integration pass replaced them with the real features; [docs/integration-pass.md](docs/integration-pass.md) lists what was wired and what was deferred, and why.
