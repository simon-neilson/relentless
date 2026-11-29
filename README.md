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

M0 is complete: the spec is approved. Next come M1 (design) and M2 (foundations).
