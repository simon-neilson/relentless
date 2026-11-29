# Relentless API

The Spring Boot backend for Relentless (see [the spec](../docs/SPEC.md), §8.3). Java 25, Spring Boot 4.2, Maven, PostgreSQL 18.

## What's here (M2 foundations)

| Package | What it does | Spec |
|---|---|---|
| `auth` | Invite-only registration, email and password sign-in (Argon2id), 15-minute JWT access tokens, rotating refresh tokens with reuse detection, sign-in rate limiting, sign-out, and the `--mint-invite` command | FR-ACC-01, FR-ACC-02, §9.3 |
| `user` | `GET` / `PATCH /api/v1/me`: the profile | FR-ACC-04 |
| `consent` | `GET` / `POST /api/v1/me/consents`: terms, privacy, health data and AI processing, versioned | FR-ACC-03, FR-DATA-04, §9.4 |
| `settings` | `GET` / `PATCH /api/v1/settings`, with defaults in [`settings/defaults.yml`](src/main/resources/settings/defaults.yml) | FR-SET-01, FR-SET-02, P1 |
| `privacy` | The audit trail, `POST /api/v1/me/export` and `DELETE /api/v1/me` | FR-DATA-01, FR-DATA-03, §9.3 |
| `ai` | The Anthropic client bean. No AI features yet | §6.1 |
| `context` | `/api/v1/context/sections`: the sections that tell the coach who you are, seeded from [`context/section-templates.yml`](src/main/resources/context/section-templates.yml). Read, change, add your own, delete, history and restore. Every change is a new version; Health & medical is stored encrypted | FR-CTX-01 to FR-CTX-05, §9.2 |
| `logging` | Days, food and drink, activity and measurements: `/api/v1/days`, `/api/v1/entries`, and `/api/v1/measurement-types` with definitions that are versioned, seeded from [`logging/measurement-types.yml`](src/main/resources/logging/measurement-types.yml). `EntryService` is the one way entries are written: forms, Claude's tools, drafts, imports, device sync and workouts all go through it. Blood pressure is stored encrypted | FR-FOOD-06, FR-FOOD-07, FR-ACT-02, FR-MEAS-01 to FR-MEAS-05, §5.1 |
| `history` | Changesets: every change to an entry keeps its before-and-after state. `/api/v1/history`, undo (`/api/v1/changesets/{id}/undo`) and putting a day, range or batch back as it was (`/api/v1/revert`, with a dry run), asking when later edits touched the same entries | FR-HIST-01 to FR-HIST-03, D15 |
| `drafts` | Proposed entries from back-fills, imports and photos (`/api/v1/drafts`), reviewed day by day and saved as one changeset per commit | FR-BACK-03, FR-BACK-06 |
| `coach` | The coach (SPEC §4.9). `GET` / `POST /api/v1/briefings/today` writes the daily briefing on the first open of the day and streams it over Server-Sent Events. `/api/v1/reviews` lists reviews and writes the weekly review (always with the body and energy chart) and the review of a session (`/reviews/sessions/{id}`). `/api/v1/coach/questions` answers questions, with follow-ups that replay the conversation unchanged, and `/api/v1/coach/feedback` gives a short reaction after a log, unless `feedback.postLog` is off. Prompts are assembled from the versioned instructions in [`coach/prompts/`](src/main/resources/coach/prompts) and the user's in-scope context, with the default [Reports template](src/main/resources/coach/reports-default.md) until they write their own. Tasks run on Opus 5.5 per [`coach/tasks.yml`](src/main/resources/coach/tasks.yml), with Anthropic's server-side refusal fallback. Every figure must cite a tool result (`{{stat:s1}}`), and warning signs from [`coach/red-flags.yml`](src/main/resources/coach/red-flags.yml) always get an alert. Outputs are stored encrypted in `coach_output`. See [How the coach works](#how-the-coach-works) | FR-COACH-01 to FR-COACH-08, §6.3, §6.5, §6.6 |
| `coach.proposals` | Coach-proposed context edits: the coach's `propose_context_edit` tool files a section's whole new text and why; `/api/v1/context/proposals` lists them with the current text, and accepting applies one (or the user's pick of its changes) through `ContextService` as a new version, only while the section is still at the version it was written against. Stored encrypted | FR-CTX-08, FR-CTX-10 |
| `coach.usage` | The monthly AI budget (warn at 80%, pause at 100%, from the `ai.monthlyBudgetAud` setting) and `GET /api/v1/usage`, spend by task. It reads the usage ledger through an interface shaped like M4's `ai.usage.UsageLedger`; until that lands, an in-memory stand-in costs calls with [`coach/model-prices.yml`](src/main/resources/coach/model-prices.yml) and forgets them on restart | FR-SET-04, FR-AI-05, §6.8 |
| `common` | Database URLs, row-level security, field encryption, JSON logging, errors, OpenAPI | §9.2, §9.3, NFR-OBS-01 |

### How user data is isolated

Every query is scoped by `user_id` in the service layer. Postgres row-level security is a second layer:

1. Each service method that touches user data starts its transaction with `RowLevelSecurity.bindUser(userId)`.
2. That sets `app.user_id` for the transaction only.
3. The policies in [`V2__enable_row_level_security.sql`](src/main/resources/db/migration/V2__enable_row_level_security.sql) then show the app's database role only that user's rows.

If a method forgets to bind, it fails closed: it sees no user rows at all. The app connects as `relentless_app`, which can't bypass row-level security. Migrations run as `relentless_owner`.

Sign-in has to find a user before it knows who they are. A few `security definer` functions handle this, and they return only an id or a yes/no.

[`RowLevelSecurityIntegrationTest`](src/test/java/app/relentless/common/db/RowLevelSecurityIntegrationTest.java) proves that one user can't read or change another's rows, even with no `WHERE` clause.

### How sensitive fields are encrypted

The sensitive health class (Health & medical context, medications, conditions, blood pressure) gets field-level encryption on top of the database's own (SPEC §9.2). It's envelope encryption:

1. Each user has one 256-bit data key. `FieldCipher.encrypt(userId, field, text)` encrypts a value with it (AES-256-GCM) and returns text to store in place of the plaintext.
2. The data key is stored only in wrapped form, in `user_data_key`. A Cloud KMS key wraps and unwraps it (`KmsKeyWrapper`), and that key never leaves Google's key service.
3. So the database, or a backup of it, can't read these fields by itself. Deleting an account deletes its data key.

An unwrapped data key is kept in memory for five minutes (`relentless.encryption.data-key-cache`), so a run of requests calls Cloud KMS once. The cache saves only that call: every use still reads the user's wrapped key from the database, so row-level security decides who gets a key.

Each value is bound to its user and to a field name, so it doesn't decrypt in another user's row or another column. `ContextService` uses it for sections whose template says `sensitive: true` (Health & medical), and records a `SENSITIVE_CONTEXT_READ` audit event each time one is decrypted and returned.

Locally and in tests there's no Cloud KMS. The `local` and `test` profiles set `relentless.encryption.local-secret`, and data keys are wrapped with a key derived from that phrase (`LocalKeyWrapper`). In production the app won't start unless it can wrap and unwrap a key with Cloud KMS, so a deploy with a missing key or missing permission fails and the previous revision keeps serving.

### How changes are recorded

Every write to an entry goes through `EntryService`, which opens a changeset (`ChangesetService.open`) and records each entry's state before and after (`entity_revision`). The state is the row as stored, so encrypted values stay encrypted in the history.

- **Undo** puts each entry back to its state before the changeset. If a later change touched the same entry, the API answers 409 with the conflicts, and the app asks whether to keep those later changes (`KEEP_LATER`) or discard them (`DISCARD_LATER`). An undo is a changeset too, so it can be undone.
- **Revert** puts every entry dated in a range, or touched by some changesets (an import's batches), back to its state at a chosen moment. `dryRun` shows what would change first.
- **Idempotency.** Send `Idempotency-Key` on writes. A retry with the same key returns the first result and changes nothing.

- **Overrides** (`/api/v1/overrides`) replace, top up or exclude a device value, and are changesets too. `GET /api/v1/effective` gives each day's steps and active calories after them: the override if there is one, otherwise the device value, otherwise the logged value (FR-HIST-04).

Another feature's entities can join the history by providing a `RevisionStore` bean.

### How the coach works

A coaching run starts with a quick check (consent to AI processing, the monthly budget, and no other run of the same output in progress), which answers 403, 429 or 409 straight away. The output is then recorded as being written, and the run happens off the request thread:

1. **The prompt** (SPEC §6.3) is the task's base instructions, then the user's profile and their active context sections in the task's scope, wrapped as data, with the cache breakpoint on that block. The local time and the period covered go in a system message after it, so the cached part stays the same.
2. **The loop** (`CoachAgent`) streams each answer, records the call, runs the tools Claude asks for and sends everything back unchanged, thinking blocks included.
3. **Tools** are `CoachTool`s. The ones other milestones provide (stats, days, training, sync status) are stand-ins from [`coach/pending-tools.yml`](src/main/resources/coach/pending-tools.yml) that answer "not connected yet" until a real tool of the same name replaces them. A citable tool's result gets a reference id (`s1`, `s2`…), which the text cites and the app opens.
4. **Checks.** `ReportMarkup` finds every figure without a citation. If there are any, the coach is asked once to fix them; anything still uncited is kept in `uncitedFigures` for the app to mark. A required chart is added if the coach left it out, and a warning sign in what the user wrote always gets an alert.

The coach's loop is a stand-in for M4's agent loop and tool registry. When those land, coaching runs on them instead.

**In tests**, `CoachTestConfig` replaces Claude with `RecordedClaudeGateway`, which plays back Messages API responses from `src/test/resources/coach/recorded/`. It also adds fixture tools that answer from `src/test/resources/coach/fixtures/`. No test calls Claude.

## Run it locally

You need Java 25, and Docker Desktop running. Maven comes with the project (`./mvnw`).

```bash
export JAVA_HOME="$(brew --prefix openjdk@25)/libexec/openjdk.jdk/Contents/Home"
```

1. **Start Postgres.** It creates the same two roles as on Neon, so row-level security behaves the same way.

   ```bash
   docker compose up -d --wait
   ```

2. **Start the API** on <http://localhost:8080>. Flyway migrates the database on start-up.

   ```bash
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=local
   ```

   Add `PORT=8081` in front if port 8080 is in use. Without `JWT_SIGNING_KEY` set, the local profile uses a random signing key, so tokens stop working when you restart.

3. **Create an invite** once the API has started (so the database is migrated), then register with it (in the app, or at <http://localhost:8080/swagger-ui.html>):

   ```bash
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=local -Dspring-boot.run.arguments=--mint-invite
   ```

   The code is printed once. Add `--valid-days=14` to change how long it lasts (7 days by default).

To start again with an empty database, run `docker compose down -v`.

### Calling Claude locally

AI features aren't built yet. When they are, set `ANTHROPIC_API_KEY` before starting the API. Without it, the app still starts, because the client is only created when it's first used.

## Tests and checks

```bash
./mvnw verify
```

This runs everything CI runs on the backend:

- **Unit tests**, with JUnit 5 and AssertJ.
- **Integration tests.** These start a real Postgres 18 in Docker (Testcontainers), set up by the same script as `docker compose`, and call the API through MockMvc with real tokens. They cover the auth flows (including refresh-token reuse), cross-user isolation, consents, settings, export, deletion, and a check that logs contain no personal data.
- **Formatting**, with Spotless and Palantir Java Format. Run `./mvnw spotless:apply` to fix it.
- **SpotBugs with FindSecBugs.** Accepted exceptions, each with its reason, are in [`spotbugs-exclude.xml`](spotbugs-exclude.xml).
- **The OpenAPI spec check.** The code's spec must match the committed [`openapi.json`](openapi.json). See below.

### The OpenAPI spec

[`openapi.json`](openapi.json) is the API contract, committed so that every API change shows up in review as a diff. Generate the Flutter client from this file too, rather than from a copy, so there's only one spec.

[`OpenApiSpecIntegrationTest`](src/test/java/app/relentless/OpenApiSpecIntegrationTest.java) fetches `/v3/api-docs`, writes it in a stable form (keys sorted, two-space indents), and fails if the result differs from the committed file. It always saves what the code produces to `target/openapi.json`, so you can diff the two.

Mark every response field that can be null with `@Schema(nullable = true)`. The API writes empty fields as `null`, and the Flutter client generated from the spec rejects a null it wasn't told to expect. Enums need nothing more: `OpenApiConfig` adds `null` to a nullable enum's values, as JSON Schema requires. Fields with no type, like a setting's `value`, already allow null.

When you change the API on purpose, regenerate the file and commit it with your change:

```bash
./mvnw test -Dtest=OpenApiSpecIntegrationTest -Dopenapi.update=true
```

If two handler methods share a name (two `get` methods, say), give each an explicit `@Operation(operationId = ...)`. Otherwise springdoc numbers them in whatever order it finds them, and the names in the spec and the client change at random. `ApiSurfaceIntegrationTest` catches this.

## Configuration

Settings live in [`application.yml`](src/main/resources/application.yml). Secrets only ever come from environment variables, which Cloud Run fills from Secret Manager:

| Variable | Secret | Use |
|---|---|---|
| `DB_URL_APP` | `db-url-app` | `postgres://` URI for the restricted app role, using Neon's pooled endpoint. Used at runtime. |
| `DB_URL_MIGRATOR` | `db-url-migrator` | `postgres://` URI for the owner role, using the direct endpoint. Used only by Flyway. |
| `JWT_SIGNING_KEY` | `jwt-signing-key` | Base64 HMAC key of at least 64 bytes, for access tokens |
| `ANTHROPIC_API_KEY` | `anthropic-api-key` | Claude API key |

One more variable isn't a secret: `FIELD_ENCRYPTION_KMS_KEY`, the name of the Cloud KMS key that wraps users' data keys. `deploy.yml` sets it from the repository variable `GCP_KMS_KEY`.

`DatabaseUrlEnvironmentPostProcessor` turns the two `postgres://` URIs into Spring's JDBC URL, user and password settings.

Profiles:

| Profile | Use |
|---|---|
| `local` | Docker Compose Postgres, and a random JWT key if none is set |
| `prod` | Cloud Run: JSON logs for Cloud Logging and Error Reporting, and no API docs |
| `cli` | Turned on automatically by `--mint-invite`: no web server and no migrations, so it needs only `DB_URL_APP` |
| `aot-training` | Only for the AOT cache training run inside the Docker build |

### Logs

In production each log line is a JSON object (`CloudLoggingFormatter`). Request bodies are never logged. Code must never log emails, tokens, invite codes or health data; log ids instead. `LogHygieneIntegrationTest` checks this.

## Deploying

Merging to `main` runs [`.github/workflows/deploy.yml`](../.github/workflows/deploy.yml). There's nothing to do by hand.

1. GitHub signs in to Google Cloud with Workload Identity Federation, as `relentless-deployer`. There are no stored keys, and Google only accepts tokens from `main`.
2. It builds the image from the [`Dockerfile`](Dockerfile) and pushes it to Artifact Registry, tagged with the commit SHA.
3. It deploys Cloud Run service `relentless-api` in `australia-southeast1`:
   - as `relentless-runtime`
   - 0–2 instances, 1 vCPU and 1 GiB, with startup CPU boost
   - with the four secrets above as environment variables
4. Flyway migrations run as the new revision starts. They're forward-only.
5. A smoke test calls `/actuator/health`, which also checks the database.

The service allows unauthenticated requests at the Cloud Run level, because the phone calls it directly. The API itself requires its own access tokens on everything except sign-in and the health check.

### First deploy: the owner's account

After the first deploy, create the owner's invite against the production database from your Mac. You need `gcloud` signed in. The command connects as the restricted app role only; its database URL goes straight from Secret Manager into the command's environment and is never printed.

```bash
./mvnw -q package -DskipTests
```

```bash
DB_URL_APP="$(gcloud secrets versions access latest --secret=db-url-app --project=relentless-prod-4f56)" java -jar target/relentless-api.jar --mint-invite
```

Enter the printed code in the app to register.

### Fast cold starts

The service scales to zero, so the first request after a quiet spell waits for start-up. The image keeps this short:

- The jar is extracted rather than run as a nested jar.
- The Docker build does a training run that writes a Java AOT cache (`-XX:AOTCache`). Classes are then pre-loaded and pre-linked at start-up.
- The Anthropic client is created lazily, on first use.
- Cloud Run's startup CPU boost gives extra CPU while the app starts.

Global lazy initialisation is deliberately off. It would only move the work to the first request, which is the one that's waiting.
