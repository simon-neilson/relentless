# Working on Relentless

Read this before changing anything. The specification is [docs/SPEC.md](docs/SPEC.md) and the design system is [docs/design/DESIGN.md](docs/design/DESIGN.md). The backend and app READMEs cover running, testing and generated code: [backend/README.md](backend/README.md), [mobile/README.md](mobile/README.md).

## Read only what you need

The docs are large (SPEC alone is about 64,000 tokens), so don't read them whole.

- **SPEC:** `grep -n '^##' docs/SPEC.md` gives its section map with line numbers. Read only the sections your change touches, and find requirements by id (`grep -n 'FR-TRN-25' docs/SPEC.md`). Decisions are §14, open questions §15.
- **DESIGN:** only for UI work, and only the sections you need (`grep -n '^##' docs/design/DESIGN.md`).
- **READMEs:** by heading, when you need to run, test or generate something.
- [docs/history/](docs/history/) is finished work, kept for reference. Don't read it for new work.

## Principles

- **Context is configuration.** A user's goals, health factors and preferences come from their context sections (SPEC §4.2). Never hardcode anything about a particular user.
- **Examples are examples.** A gym session, eye exercises or a study site, when the owner or the spec names one, is a single case of something general and open-ended that is held as data: session categories, session types and connected sources (SPEC FR-TRN-39, §4.21). Never name a particular one in code, a query, a screen or a prompt, and assume more will be added.
- **Only what was done.** Nothing creates, assumes or estimates a session that wasn't done (SPEC FR-TRN-45). A missed session stays missed.
- **The repo is public.** Commit no personal data: no names, emails, real health figures, or exports of anyone's logs. Test fixtures use made-up figures.
- **Health data stays out of logs**, and secrets are never printed or committed. Secrets live in Google Secret Manager.
- **One home for each rule.** A rule the apps show (a figure's places, whether a goal is on pace, what counts as a count) is worked out on the server and sent ready to show; the apps only word it. If the phone, web or watch must work it out too, it gets shared cases in `testdata/` and a row in [docs/RULES.md](docs/RULES.md). Check that page, and `git grep` the rule's name across `mobile/lib` and `web/src`, before writing one.
- **Code a person can maintain.** Prefer changing or reusing what's there to adding beside it. Keep functions small enough to read in one go (the complexity budgets fail CI on new or grown outliers), split a class before it needs ten collaborators, and delete what a change makes unused. A weekly code health check posts size and complexity in the project chat.

## Git and pull requests

- GitHub Flow: one branch per piece of work, a pull request to `main`, squash merges. Never push to `main` or force-push a shared branch. One session works on a branch at a time.
- **Before every push, run `tool/check.sh`.** It runs the checks CI fails on most (formatting, compile, SpotBugs, generated code, `flutter analyze`) in about a minute per part, and fixes formatting for you. It runs no tests: run the ones your change touches, and leave the full suites to CI.
- The owner has given standing approval for a session to squash-merge its own pull request once CI is green and it's conflict-free. When you open one, turn on auto-merge (squash) so it merges itself when CI passes, rather than waiting for CI. If auto-merge isn't available, merge it yourself once it's green. Merging to `main` deploys, so a merge is a production change. When `main` moves, a workflow checks every pull request set to auto-merge again, merged with the latest `main`, before it can merge (infra/README.md, "Merging"). If that check fails on a conflict, merge `main` into your branch yourself.
- Group small related fixes into one pull request rather than one each.
- List any stub that stands in for unfinished work in the pull request body, and tag it in code with a comment that starts `INTEGRATION`, then the area in brackets and what to wire, so `git grep` finds every one.
- Make preview images only for new screens and redesigns. Post them with the pull request, and don't wait on them.

## Backend (Java 25, Spring Boot 4, Maven)

- Package by feature under `app.relentless`.
- **Flyway versions are timestamps**, `V{yyyyMMddHHmm}__description.sql`, so parallel branches don't collide. Out-of-order migrations are allowed.
- **API types need unique simple class names.** springdoc names schemas by simple class name, so two `Proposal` records in different packages silently overwrite each other in the spec.
- **After an API change**, regenerate `backend/openapi.json` (backend README, "The OpenAPI spec"), the app's client (`dart run swagger_parser` in `mobile/`) and the web's types (`npm run gen:api` in `web/`). Do it once, when the API for your change is settled, not after every edit. When merging main in, regenerate them rather than hand-merging them.
- Mark nullable response fields with `@Schema(nullable = true)`.

## App (Flutter)

- Use the Midnight Glass tokens and components. Don't hard-code colours or sizes.
- Strings live in `lib/l10n/app_en.arb`. The Dart files generated from it aren't committed: `flutter pub get` and every build write them.
- Golden tests are rendered on Linux, so CI checks them and a Mac skips them. Update goldens from CI's `goldens` artifact (mobile README).
- Put anything half-built behind a switch, so no screen on `main` is broken.
- Nothing at the bottom of a screen or sheet may sit under the phone's navigation bar. Open sheets with `showAppSheet`, pin actions in a `BottomActionBar`, and pad full-screen scroll views with `.clearSystemBar(context)` (DESIGN.md §3, "Bottom insets"). A guard test fails otherwise.

## Web (TypeScript, React)

- `web/` is the web client (SPEC §4.19, §8.8, ADR 0007): a web app in its own right, designed for a computer, not a copy of the phone's screens. See [web/README.md](web/README.md) and [docs/design/WEB.md](docs/design/WEB.md).
- Use the CSS variables generated from `docs/design/tokens.json` (`npm run tokens`). Don't hard-code colours or sizes.
- Nothing about a user's health goes into browser storage (FR-WEB-11). Only harmless preferences, such as panel widths, may be kept in `localStorage`.
- Run `npm run check` in `web/` before pushing (types, lint, format, tests). `tool/check.sh` runs it when `web/` changes.

## Running things locally

- Cloud sessions in the `relentless` environment start with JDK 25 and Flutter installed.
- With several sessions on one machine, run heavy commands (`mvn`, `./gradlew`, `flutter test`, Testcontainers) through `tool/heavy.sh <command>`. It lets three run at once at low priority. Prefer targeted tests locally and leave the full suite to CI.
- Don't run `flutter build ... --release` or Android emulators locally. They trigger macOS permission prompts that stall unattended work. The release APK is built by the Android APK workflow.

## CI and deploys

- Workflows run on GitHub's `ubuntu-latest` runners. Deploy, the Android APK and the backup always do. Only the owner can point CI at the self-hosted runners on their Mac (the repo variable `CI_RUNS_ON`, infra/README.md "CI runners"), and pull requests from forks need the owner's approval before they run. Never switch runners yourself, and never add other self-hosted runners: on a public repo, a fork's pull request could run code on them.
- Merging to `main` deploys the API to Cloud Run (Sydney) and publishes the phone APK to the `latest-android` pre-release ([docs/SETUP.md](docs/SETUP.md)).
