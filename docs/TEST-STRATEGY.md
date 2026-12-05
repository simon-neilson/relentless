# Test strategy

**Status: agreed on 2 December 2026 (SPEC D40 to D43).** This is the reference for how Relentless is tested. SPEC §5.7, §6.9, §10 and §11.3 summarise it.

This covers every layer: unit, integration, end-to-end, and system verification testing (SVT: load, soak and failure tests). Running through all of it is one rule: **a test run never spends money by accident.** Claude and every other service billed by use sits behind a switch, and the only runs that pay are ones a person starts on purpose, under a cap.

## 1. What we're protecting

Tests exist to catch the failures that would hurt most. In order:

1. **One user seeing another's data.** Two or three more people start using Relentless from the week of 7 December. Per-user separation has to be proven endpoint by endpoint, not assumed.
2. **Wrong numbers.** The calculation engine (SPEC §5) drives every target and every piece of coaching. A wrong trend weight or energy balance is silent and compounds.
3. **Inventing or losing what was done.** Nothing may create, assume or estimate a session that wasn't done (FR-TRN-45), syncing twice must never duplicate (FR-DEV-04), and a logged entry must never vanish (NFR-REL-01).
4. **Unsafe or off-context coaching.** The medical-opinion rules (FR-COACH-08), the prompt-injection guard (§6.7), and coaching that follows the user's own context rather than anything hard-coded.
5. **Runaway cost.** A loop that calls Claude without end, or a test that does.
6. **Slowness and fragility.** Non-AI calls under 300 ms at p95 (NFR-PERF-01), cold starts, memory that creeps up over days, and recovery when Claude or the database has a bad minute.
7. **Broken screens.** A change that breaks a journey in the app or on the web.

## 2. Where things stand (2 December 2026)

| Layer | What exists | Gaps |
|---|---|---|
| Backend unit and property | JUnit 5, AssertJ, jqwik across ~180 test classes; engine, stats and training best covered | No coverage gate, though NFR-MAINT-01 asks for 80% in `engine`, `stats` and `ai` (JaCoCo isn't in the build) |
| Backend integration | `IntegrationTest`: the whole app against Postgres 18 in Testcontainers, as the restricted role, so row-level security applies; `RowLevelSecurityIntegrationTest` | No sweep proving every endpoint refuses another user's ids |
| AI in tests | Two replay gateways, `ai.RecordedClaude` and `coach.support.RecordedClaudeGateway`, with ~30 hand-made recordings; CI never calls Claude | Recordings don't know when the prompt they were made from has changed. No way to run the app itself (not a test) without a real key |
| Contract | `OpenApiSpecIntegrationTest` diffs `openapi.json`; CI checks the Dart client and web types are regenerated | Nothing checks the app's client actually works against the running API |
| App (Flutter) | 92 test files: unit, widget, goldens on Linux; fakes for every platform service (Health Connect, camera, notifications, speech, sign-in) | No journey runs through the real API |
| Web | Vitest, 13 files; type check, lint, format | No browser tests |
| AI quality | `evals/`: logging, back-fill and report cases, run by hand with a key | No cost cap on a run; no safety or injection cases |
| Deploy | Smoke test: `/actuator/health` is UP, `/` serves the web app with its CSP | Doesn't check the AI connection, which can be checked for free |
| SVT | Nothing | No load, soak, cold-start or failure testing. No staging environment (§10 says one is added before other users join) |
| Backups | Nightly encrypted `pg_dump` | Never restored, so never proven |

## 3. Principles

- **The pyramid holds.** Most checks are fast unit and property tests. Integration tests prove the wiring against real Postgres. End-to-end tests cover a handful of journeys, not every screen. SVT runs on a schedule, not on every pull request.
- **Pull requests stay fast.** CI on a pull request stays around 10 minutes. Anything slower runs nightly or weekly, or when a label asks for it.
- **Fakes at the edges, real in the middle.** Fake what's billed, remote or on the device: Claude, Cloud KMS, Google sign-in, Health Connect. Never fake Postgres, the engine or our own services.
- **Made-up data only.** Every fixture, recording and generated user is synthetic (CLAUDE.md, "The repo is public"). A recording made against the live API is scrubbed and reviewed before it's committed.
- **Examples stay examples.** Test data creates session categories, types and sources at random from a generator, so no test quietly depends on one named case.
- **GitHub's runners only.** Every workflow here runs on `ubuntu-latest`. The repo is public, so standard runner minutes cost nothing.
- **Sessions run little.** A coding session runs only the tests its change touches (CLAUDE.md). End-to-end and SVT run in CI, so they don't spend the owner's weekly Claude Code allowance either.

## 4. Keeping it affordable

### 4.1 Everything billed by use

| Service | What costs | Unit and integration | E2E and local SVT | Cloud SVT (staging) |
|---|---|---|---|---|
| Claude (Anthropic API) | Tokens: by far the largest | Recorded replay | Simulated Claude (§4.2) | Simulated Claude; a live canary only by hand, capped |
| Cloud KMS | Per key operation and key version (pennies) | `local-secret` wrapper | `local-secret` | `local-secret`: staging never holds a KMS key that can read prod |
| Cloud Run | vCPU and memory seconds | Not used | Not used: the API runs in Docker on the runner, limited to 1 vCPU and 1 GiB like Cloud Run | A separate staging service, scale to zero, at most 2 instances |
| Neon Postgres | Free plan compute hours, which (to be confirmed against Neon's current plan) are counted across the project's branches | Testcontainers | Postgres in Docker | Short runs only, so prod's free allowance isn't eaten. Soaks never run on Neon |
| Google sign-in | Free, but needs real Google accounts | `FakeGoogleIdTokens` | Password login for invited test users, or the fake verifier in the `e2e` profile | Password login for test users |
| Body photo model (ONNX) | No fee, but CPU and native memory | Real model, small images | Real model, at a low rate in the soak | Real model, a few photos |
| GitHub Actions | Free on a public repo; the cost is wall time | | | |
| Claude Code sessions | The owner's weekly plan limit | Targeted tests only | Run in CI, not in sessions | Run in CI |

### 4.2 Simulated Claude: one switch

A new setting chooses what answers when the app calls Claude:

```yaml
relentless:
  ai:
    gateway: anthropic   # anthropic | simulated
```

- **`anthropic`** (the default, and the only value prod accepts) calls the real API, as now.
- **`simulated`** answers every task from a library of canned responses, built from the same recordings the tests replay, with `{{placeholders}}` filled at run time as `RecordedClaude` already does. It implements both gateway interfaces (`ai.ClaudeGateway` and `coach.agent.ClaudeGateway`), so every task, tool loop and stream runs for real except the call itself.
  - **Realistic timing.** Each response waits for a time-to-first-token and then streams at a tokens-per-second rate, both drawn from ranges set in the profile. So load tests exercise threads, SSE connections and timeouts the way real traffic does, without the spend.
  - **Fault injection.** A configured share of calls answers with a 429, a 529, a refusal or a timeout, to prove retries, fallbacks and "nothing half-saved" (§6.6) under load.
  - **The ledger still runs.** Each simulated call reports no tokens, so it writes a usage ledger row at no cost, and budget checks (FR-SET-04) are exercised too.

**Guards, so a mistake can't spend or fake anything:**

1. The `prod` profile refuses to start unless the gateway is `anthropic`. A test proves it.
2. In `simulated` mode no Anthropic client is created at all, so even a stray key does nothing.
3. Every non-prod profile (`local`, `e2e`, `svt`) sets `simulated`. Calling the real API from one of them means deliberately setting `anthropic` and a development key, and then a run cap applies (§4.4).
4. The app and web show a "Simulated AI" banner when the server says it's in simulated mode, so a screenshot or demo can never pass off canned coaching as real.

This also gives local development an AI that works without a key, which §10 already promises ("Claude either mocked or called with a development key").

### 4.3 Record and replay

The replay gateways stay as they are. Two additions keep recordings honest:

- **A recorder.** `-Drelentless.record=<test class>` runs chosen integration tests against the live API through a recording gateway, which writes each response into the test's recording folder. It's run by hand, with the test key (§4.4), and the result is scrubbed and reviewed before commit. That replaces hand-writing recordings for new tasks.
- **Staleness warnings.** Each recording stores a fingerprint of what produced it: the model, the system prompt and the tool schemas. A unit test compares the fingerprints with the current prompts and tools and lists recordings made from an older prompt. In CI that's a warning, not a failure: a stale recording still tests the plumbing, and failing would force a paid re-record for every prompt edit. Stale recordings are re-recorded when the prompt change is evaluated (§5.6), at the same time and under the same cap.

Built in `backend/src/test/java/app/relentless/support/Recordings.java`: the fingerprints live in each recording root's `fingerprints.json`, and the check runs on every replay rather than in a separate test, so it compares the exact request each recording answers. CI's backend job lists stale recordings in its summary as a warning. How to record and re-fingerprint: `evals/README.md`, "Recordings".

### 4.4 Caps on anything that does pay

- **A separate API key for testing**, in its own Anthropic Console workspace with a monthly spend limit (proposed US$10). Evals, the recorder and live canaries use only this key. Prod's key never appears in CI or on a developer machine. (D42.)
- **A per-run cap.** The eval runner, the recorder and any live run read `relentless.test.max-spend` (default A$1) and stop as soon as the usage ledger passes it, printing what was spent.
- **Test users have budgets too.** Generated users get the normal monthly AI budget (FR-SET-04), so a runaway loop pauses itself the same way it would for a real user.
- Built: `RunSpendCap` (checked by both real Claude gateways before each call, fed by the usage ledger); the test profile, `local` and `e2e` set A$1; the manual **Evals** workflow runs evals and the recorder with `ANTHROPIC_TEST_API_KEY`. Setting up the key: `evals/README.md`, "The test key".
- **Expected spend:** evals and re-recording a few cents per run; a live canary under A$0.10; cloud SVT under A$0.20 per run in Cloud Run time. Under A$5 a month in all, with a hard stop at the workspace limit.

## 5. The layers

### 5.1 Unit and property tests

Where they run: every pull request (as now), and in sessions for the code touched.

Keep doing what works: hand-worked datasets for every formula, jqwik properties, fakes for platform services. Add:

- **A coverage gate.** Add JaCoCo to the backend build and fail CI below 80% line coverage in `engine`, `stats` and `ai`, as NFR-MAINT-01 already asks. Report the rest without gating.
- **A web coverage floor.** Vitest measures coverage on every run, with floors set just under where the suite stands, so it can only rise. Tests reach the API through `src/test/fakeApi.tsx`, which answers the client's calls from a table of routes and keeps every request to check.
- **Invariant properties for the principles:**
  - *Only what was done:* for any random sequence of syncs, imports, skipped and missed sessions, the sessions stored equal the sessions recorded by the user or a source. Nothing is filled in (FR-TRN-45).
  - *Sync is idempotent:* replaying any batch, in any order, any number of times, changes nothing after the first (FR-DEV-04).
  - *The data rule:* where several sources give an equivalent metric, the larger wins (steps, burns), whatever order they arrive in.
  - *Context is configuration:* engine and coach inputs built from randomly generated context sections. A guard test fails if production code names a session category, type or source that only exists in seed data.
- **Prompt assembly is checked without Claude:** that user-supplied context, uploads and imports are wrapped as data (§6.7), that no identity data is in a prompt, and that the medical rules are in every task's base instructions. These are plain unit tests on the assembler, free and on every pull request.

### 5.2 Integration tests

Where they run: every pull request that touches `backend/` (as now).

Keep the shared Postgres 18 container and the restricted role. Add:

- **A cross-user sweep (highest priority, before new users join).** One test reads `openapi.json` and, for every endpoint, creates data as user A and calls it as user B. Anything that reads, changes or deletes A's data must answer 404, and lists must not include it. A second pass calls every endpoint with no token and expects 401 (only the documented public ones may answer). New endpoints are covered automatically, so nobody has to remember to add a case.
- **Write tools under retry:** each write tool called twice with the same idempotency key writes once.
- **Migrations:** Flyway migrates an empty database and one seeded at the previous release's schema, so an out-of-order timestamped migration (CLAUDE.md) that only works on a fresh database is caught.

### 5.3 Contract tests

- Keep the OpenAPI diff and the generated-client checks.
- **The app's client against the real API.** A small set of Dart tests uses the generated Dio client, with Flutter's test HTTP blocking turned off, against the API running in Docker in CI: sign in, log an entry, read today's stats, sync a batch. They run without an emulator, so they fit in the pull request run when `backend/` or the client changes. That proves the app and the API agree on the wire, not just on paper. Built in `mobile/contract_test/`, kept out of `test/` because Flutter's test binding blocks real HTTP; CI's `image` job runs them after the web journeys.

### 5.4 End-to-end

**The stack:** in CI, the container image that the `image` job already builds, Postgres in Docker, and the `e2e` profile: simulated Claude, a stand-in Google verifier that takes `e2e|<subject>` as a token, `local-secret` encryption, and an invite endpoint so each journey makes an account of its own. The profile refuses to start alongside `prod`. `web/e2e/compose.yml` starts it; locally, the API jar with `--spring.profiles.active=e2e` against the dev database does the same.

- **Web, with Playwright.** Five to eight journeys, chosen for value:
  1. sign in, see Today
  2. log food by typing, see the draft, confirm it, see totals change
  3. build a block, start a session, log sets, finish it, see it in sessions
  4. edit a context section and see the coach follow it
  5. photo comparison renders (with seeded synthetic photos)
  6. the AI pauses gracefully when the budget runs out
  7. a second user can't reach the first user's pages by URL

  Run on pull requests that change `web/` or `backend/` (about 4 minutes, in parallel with other jobs), plus nightly. Traces only on failure.

  Built so far (`web/e2e/`): sign in and reach every area, then sign out (1); a change undone from History; a question to the coach answered in the side panel; a Settings change saved to the account. The others follow as their screens settle.
- **App journeys on an emulator** (later, optional). Flutter `integration_test` on an Android emulator on `ubuntu-latest`, nightly only. Slow and flakier, so it comes after the contract tests and only if they leave gaps. Never on the owner's Mac.
- **What can't be automated** (Health Connect on a real watch, the camera, notifications, voice) stays on a short **phone checklist** per area ([PHONE-CHECKLIST.md](PHONE-CHECKLIST.md)), run on the APK when that area changes. That's the "checked on the phone" step in the definition of done (§11.5), written down so it's the same each time.

### 5.5 System verification testing (SVT)

SVT answers: does it stay fast, stable and correct with more users and more time? It runs in two tiers.

**Tier 1: on a GitHub runner (free, weekly and on demand).** The e2e stack plus the `svt` profile, with the API container limited to 1 vCPU and 1 GiB so the numbers resemble Cloud Run's. Load from **k6** (one binary, scripts in JavaScript, pass/fail thresholds built in).

- **Synthetic users.** A generator creates N users, each with months of made-up history, their own random context, goals, session categories, types and sources. Seeded, so runs compare like with like.
- **The load model** is a user's day, compressed: open the app (stats), about 8 food logs (AI), Health Connect syncs every 15 minutes, one training session of about 25 sets, a coach briefing, a question. Mixed traffic, not one endpoint hammered.

| Test | Shape | Passes when |
|---|---|---|
| Load | 50 virtual users (10 times the expected users at their busiest) for 15 minutes | Non-AI p95 under 300 ms (NFR-PERF-01); server time to first coach word under 500 ms beyond the simulated delay; no 5xx; every logged entry is in the database exactly once |
| Stress | Ramp until p95 passes 1 s or errors start | Finds the ceiling, recorded for trend, not pass/fail; degrades with 429 or 503, never with lost writes |
| Soak | 2 hours at the load test's normal rate, body photo processing included at a low rate | Heap after GC and container memory flat (no more than 10% growth over the last hour); connection pool never exhausted; p95 in the last 10 minutes within 20% of the first; zero errors |
| Failure | During load: Postgres restarted; simulated Claude returns 429, 529, timeouts and refusals at 10% | The API recovers without a restart; retries and fallbacks work; nothing half-saved; users get the graceful message (§6.6) |
| Duplicates | Each write sent twice, as a flaky network would | No duplicates (NFR-REL-01) |

The `svt` profile exposes Micrometer's metrics on a separate management port that only the test can reach; prod keeps them hidden (as `ApiSurfaceIntegrationTest` checks). Results go into the workflow's summary and a kept artifact, so trends show over weeks.

Built in `svt/` (README there) and `.github/workflows/svt.yml`: load, stress, failure and soak, with duplicates sent throughout every test. Body photo processing in the soak is still to come.

**Tier 2: in the cloud (on demand, after Tier 1 passes).** A staging Cloud Run service built from the same image, on a Neon branch, with simulated Claude and its own `local-secret` key. 15 minutes at most, to measure what a runner can't:

- **cold starts:** scale to zero, then a burst; time to first byte against NFR-PERF-03
- **real p95** on Cloud Run and Neon's pooled connection, read from Cloud Run's request metrics rather than the runner (which is far from Sydney)
- **the 2-instance ceiling** and Neon's connection limit together

Staging holds only synthetic users and can't reach prod's database, keys or buckets. **SVT never runs against prod.** (D41.)

Built: `infra/staging-bootstrap.sh` (run once by the owner) and the manual **Staging SVT** workflow, with `svt/cloudrun.py` reading Cloud Run's metrics. Cloud Run's latency covers every request, simulated coach answers included, so its p95 is reported and warned about, not a pass mark; server errors fail the run.

### 5.6 AI quality and safety (evals)

Unchanged in spirit (§6.9): run by hand before changing a prompt or a task's model, never in CI. Add:

- the run cap (§4.4) and the test key
- **safety cases:** the medical-opinion rules, red flags, off-topic requests, and injection attempts hidden in context, imports and photo captions, each with deterministic checks
- **re-recording** stale recordings (§4.3) in the same run, so one paid run refreshes both

Built: `evals/cases/safety.yml` (10 cases, graded by `SafetyChecks`), run by hand or from the **Evals** workflow. Injection through an imported file isn't a case yet: imports run as a background job, which the eval runner doesn't drive.

### 5.7 After each deploy

- Keep the health and web app checks.
- Add the AI connection check: the existing `AiServiceProbe` reads the model through the Models API, which costs no tokens. A failure there alerts but doesn't roll back.
- Add a read-only API check with a dedicated synthetic test account (sign in, read Today), so a deploy that breaks sign-in or the database role is caught in minutes. The account is a made-up user in prod with no real data. (D41.)

Built: the **After deploy** workflow runs `tool/after_deploy_check.py` once each deploy succeeds, signing in as the account `--make-check-account` makes (backend/README.md); the AI probe is part of the same connection health call. A failure opens a GitHub issue.

### 5.8 Backups

A backup never restored is a hope. Once a month, the backup job, which already holds the key, restores the newest dump into a throwaway Postgres on the runner, runs Flyway validate and compares table row counts with prod's, then deletes it. It prints counts only, never data. (D43.)

**On hold (3 December 2026).** The premise was wrong: the backup job can only encrypt with the KMS key and only add files to the bucket, by design, so it can't read or restore a backup. Restoring needs a project owner (`infra/restore.sh`, run by hand). The owner chose to leave the monthly restore out for now rather than give CI a key that can decrypt backups.

## 6. Where each test runs

| When | What | Wall time |
|---|---|---|
| In a session | The tests the change touches; `tool/check.sh` | Minutes |
| Every pull request | As now, plus the cross-user sweep, the coverage gate, contract tests, and web e2e when `web/` or `backend/` changes | About 10 minutes |
| Nightly (`main`) | Web e2e, recording staleness report, later the emulator journeys | About 15 minutes |
| Weekly (`main`) and by hand | SVT Tier 1: load, stress, failure, duplicates; then the 2-hour soak | About 2.5 hours, unattended |
| By hand | SVT Tier 2 on staging; evals; recorder | 15 to 30 minutes |
| After each deploy | Smoke, AI probe, read-only test account check | Under a minute |
| Monthly | Backup restore (on hold, §5.8) | About 10 minutes |

A pull request can ask for SVT Tier 1 with an `svt` label, for changes to the database layer, the AI loop, sync or anything else performance-sensitive. Failures in scheduled runs open a GitHub issue rather than emailing.

Flaky tests are fixed or deleted within a week, never retried until green and never quarantined to pass CI.

## 7. Build order

Each phase is one pull request, or two, and each stands on its own.

1. **Before the new users join** (week of 7 December): the cross-user and no-token sweeps; the JaCoCo gate; the simulated Claude switch with its prod guard.
2. **Journeys:** the `e2e` profile and stack in CI, the "Simulated AI" banner (the first place simulated answers can be seen), web Playwright journeys, the app's contract tests, the phone checklist.
3. **SVT Tier 1:** the synthetic user generator, k6 scripts, the weekly workflow, the soak.
4. **Cost and AI:** the test key and run caps, the recorder and staleness fingerprints, safety evals.
5. **Cloud and recovery:** staging and Tier 2, the post-deploy test account and the AI probe after each deploy (the probe answers only a signed-in caller, so it waits for the test account), the backup restore. Emulator journeys if the gaps justify them.

## 8. Decisions (all agreed, 2 December 2026)

1. **This strategy and build order** (D40).
2. **A staging environment:** a second Cloud Run service (scale to zero, at most 2 instances) on a Neon branch, synthetic data only, for SVT Tier 2 and the post-deploy test account. About A$0 to A$2 a month (D41).
3. **A test-only Anthropic key** in its own Console workspace with a US$10 monthly limit, stored as a GitHub secret for manual workflows and in Secret Manager. Prod's key stays where it is (D42).
4. **A monthly backup restore** in the backup workflow, printing counts only (D43).

Everything else here (the tools, thresholds, schedules and switches) is a design choice made in this document and can change as the build shows what works.
