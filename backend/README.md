# Relentless API

The Spring Boot backend for Relentless (see [the spec](../docs/SPEC.md), §8.3). Java 25, Spring Boot 4.2, Maven, PostgreSQL 18.

## What's here

| Package | What it does | Spec |
|---|---|---|
| `auth` | Invite-only registration, email and password sign-in (Argon2id), 15-minute JWT access tokens, rotating refresh tokens with reuse detection, sign-in rate limiting, sign-out, and the `--mint-invite` command | FR-ACC-01, FR-ACC-02, §9.3 |
| `user` | `GET` / `PATCH /api/v1/me`: the profile | FR-ACC-04 |
| `consent` | `GET` / `POST /api/v1/me/consents`: terms, privacy, health data and AI processing, versioned | FR-ACC-03, FR-DATA-04, §9.4 |
| `settings` | `GET` / `PATCH /api/v1/settings`, with defaults in [`settings/defaults.yml`](src/main/resources/settings/defaults.yml) | FR-SET-01, FR-SET-02, P1 |
| `privacy` | The audit trail, `POST /api/v1/me/export` and `DELETE /api/v1/me` | FR-DATA-01, FR-DATA-03, §9.3 |
| `ai` | The AI core. The model catalogue ([`ai/models.yml`](src/main/resources/ai/models.yml)) and each task's settings ([`ai/tasks.yml`](src/main/resources/ai/tasks.yml)), changeable per user at `/api/v1/ai/tasks`. Also prompt assembly, the tool registry, the agent loop with escalation, and conversations at `/api/v1/conversations`, streamed as Server-Sent Events, with the reply in `DELTA` pieces as Claude writes it (on models without server-side fallback). A warning sign in what's written in the Log chat gets an `ALERT` event first, with a prompt to seek care, from the same [`coach/red-flags.yml`](src/main/resources/coach/red-flags.yml) the coach uses. The usage ledger is in `ai.usage` | §6, FR-AI-01 to FR-AI-05, FR-COACH-09 |
| `context` | `/api/v1/context/sections`: the sections that tell the coach who you are, seeded from [`context/section-templates.yml`](src/main/resources/context/section-templates.yml). Read, change, add your own, delete, history and restore. Every change is a new version; Health & medical is stored encrypted | FR-CTX-01 to FR-CTX-05, §9.2 |
| `logging` | Days, food and drink, activity and measurements: `/api/v1/days`, `/api/v1/entries`, and `/api/v1/measurement-types` with definitions that are versioned, seeded from [`logging/measurement-types.yml`](src/main/resources/logging/measurement-types.yml). `EntryService` is the one way entries are written: forms, Claude's tools, drafts, imports, device sync and workouts all go through it. Blood pressure is stored encrypted | FR-FOOD-06, FR-FOOD-07, FR-ACT-02, FR-MEAS-01 to FR-MEAS-05, §5.1 |
| `history` | Changesets: every change to an entry keeps its before-and-after state. `/api/v1/history`, undo (`/api/v1/changesets/{id}/undo`) and putting a day, range or batch back as it was (`/api/v1/revert`, with a dry run), asking when later edits touched the same entries | FR-HIST-01 to FR-HIST-03, D15 |
| `drafts` | Proposed entries from back-fills, imports and photos (`/api/v1/drafts`), reviewed day by day and saved as one changeset per commit | FR-BACK-03, FR-BACK-06 |
| `coach` | The coach (SPEC §4.9). `GET` / `POST /api/v1/briefings/today` writes the daily briefing on the first open of the day and streams it over Server-Sent Events. `/api/v1/reviews` lists reviews (one session's with `?sessionId=`) and writes the weekly review (always with the body and energy chart) and the review of a session (`/reviews/sessions/{id}`). `/api/v1/coach/questions` answers questions, with follow-ups that replay the conversation unchanged, and `/api/v1/coach/feedback` gives a short reaction after a log, unless `feedback.postLog` is off. Prompts are assembled from the versioned instructions in [`coach/prompts/`](src/main/resources/coach/prompts) and the user's in-scope context, with the default [Reports template](src/main/resources/coach/reports-default.md) until they write their own. Tasks run on Opus 5.5 per [`coach/tasks.yml`](src/main/resources/coach/tasks.yml), with Anthropic's server-side refusal fallback. Every figure must cite a tool result (`{{stat:s1}}`), and warning signs from [`coach/red-flags.yml`](src/main/resources/coach/red-flags.yml) always get an alert. Outputs are stored encrypted in `coach_output`. See [How the coach works](#how-the-coach-works) | FR-COACH-01 to FR-COACH-09, §6.3, §6.5, §6.6 |
| `coach.proposals` | Coach-proposed context edits: the coach's `propose_context_edit` tool files a section's whole new text and why; `/api/v1/context/proposals` lists them with the current text, and accepting applies one (or the user's pick of its changes) through `ContextService` as a new version, only while the section is still at the version it was written against. Stored encrypted | FR-CTX-08, FR-CTX-10 |
| `coach.usage` | The monthly AI budget (warn at 80%, pause at 100%, from the `ai.monthlyBudgetAud` setting) and `GET /api/v1/usage`, spend by task. It reads M4's usage ledger (`ai.usage.UsageLedger`), and is the `ai.BudgetGuard` that M4's agent loop checks before each call. `UsageRecorder` writes the coach's own calls to the same ledger | FR-SET-04, FR-AI-05, §6.8 |
| `sync` | Health Connect sync: `POST /api/v1/sync/health-connect` (idempotent batches from the phone), `GET /api/v1/sync/status`, `PATCH /api/v1/sync/types/{key}`, `DELETE /api/v1/sync/health-connect`. The data-type registry is [`sync/health-connect-types.yml`](src/main/resources/sync/health-connect-types.yml). See below | FR-DEV-01 to FR-DEV-09, FR-HIST-04 |
| `library` | Your usual foods (per 100 g, 100 ml, piece or serving), meal templates and habitual activities, at `/api/v1/library`. Tapping one logs it with no AI call, scaled in code. Also the one-tap chips, suggestions to save what you log often, and the estimate cache of confirmed estimates | FR-FOOD-05, FR-FOOD-09, FR-ACT-04 |
| `assistant` | The universal input's tools for Claude: logging, correcting, deleting, undo, revert (confirmed first), overrides, the library, settings and context proposals (confirmed first), back-fill drafts and the person's typical day | FR-NLI-02, FR-NLI-03, FR-NLI-06, FR-BACK-03, FR-BACK-04 |
| `reminders` | Reminders of your own and quiet hours, at `/api/v1/reminders`: a name, days of the week and a time, optionally tied to a habit, a goal or a session of the block (followed by name into the next block), with whether it's done on the phone's day. At most `reminders.maxCustom` (8). Quiet hours are saved as a whole. The phone schedules both. The assistant's `add_reminder` makes one, confirmed first | FR-NOT-03, FR-NOT-04 |
| `imports` | Bulk back-load (`/api/v1/imports`): CSV, XLSX or text up to 10 MB, parsed in memory, with only the rows kept. The old Diet sheet is recognised from its headers; otherwise Claude proposes a mapping (`import_map`). Days come in as daily totals (no AI) or itemised by Claude in the background, with the cost shown first. Either way the result is a draft, and rows already imported are skipped by their `sourceRef` | FR-BACK-06 |
| `common` | Database URLs, row-level security, field encryption, JSON logging, errors, OpenAPI | §9.2, §9.3, NFR-OBS-01 |
| `engine` | The calculation engine: days and closing, trend weight, Estimated BMR, energy balance and the smoothed deficit. Pure Java with no I/O; methods are strategies chosen by settings | §5.1–5.4, FR-ENG-03, FR-ENG-05 |
| `sharing` | Sharing with a manager, such as a personal trainer: the person's `/api/v1/me/shares` (consent, choice, stopping, the view log) and the manager's `/api/v1/me/manager` and `/api/v1/people` (their code and the people sharing with them). See [Managers](#managers) | §4.26, FR-SHR-01 to FR-SHR-12 |
| `stats` | `/api/v1/stats`, `/api/v1/trends`, `/api/v1/stats/explain`: one figure, trend or Show the working for any metric and window, and the `get_stats` / `get_trend` tools | §5.5, FR-TRD-01 to FR-TRD-06, §6.4 |

### How user data is isolated

Every query is scoped by `user_id` in the service layer. Postgres row-level security is a second layer:

1. Each service method that touches user data starts its transaction with `RowLevelSecurity.bindUser(userId)`.
2. That sets `app.user_id` for the transaction only.
3. The policies in [`V2__enable_row_level_security.sql`](src/main/resources/db/migration/V2__enable_row_level_security.sql) then show the app's database role only that user's rows.

If a method forgets to bind, it fails closed: it sees no user rows at all. The app connects as `relentless_app`, which can't bypass row-level security. Migrations run as `relentless_owner`.

Sign-in has to find a user before it knows who they are. A few `security definer` functions handle this, and they return only an id or a yes/no.

[`RowLevelSecurityIntegrationTest`](src/test/java/app/relentless/common/db/RowLevelSecurityIntegrationTest.java) proves that one user can't read or change another's rows, even with no `WHERE` clause.

### Table grants

The app role gets only the privileges it uses on each table, so append-only tables (revisions, versions, messages, the usage ledger, data keys) can't be changed or deleted even through a bug. A new table gives the app role nothing by default, so a migration that creates a table grants what the app needs:

```sql
grant select, insert on my_table to ${app_role};
```

Then add the table to [`AppRoleGrantsIntegrationTest`](src/test/java/app/relentless/common/db/AppRoleGrantsIntegrationTest.java), which fails for any table whose privileges aren't listed there, or that has no row-level security.

### Database functions

Every database function (sign-in lookups, row-level security helpers, the admin console's reads, sharing, demo accounts) has one current definition, in a repeatable migration: `src/main/resources/db/migration/R__*.sql`, one file per area. Flyway runs a repeatable migration again whenever the file changes, after all versioned ones, so you change a function by editing it there, and the pull request's diff shows only what changed.

- **Change a body:** edit it in its `R__` file. Keep `create or replace function`, and its `revoke`/`grant` lines after it.
- **Add a function:** add it to the `R__` file for its area. If a versioned migration needs it straight away (a trigger or policy it creates), that migration may `create function` it too, with the same definition; from then on the `R__` file is the one to change.
- **Change its arguments or result:** `create or replace` can't. Drop the old one in a versioned migration (`drop function f(old types);`) and edit the `R__` file in the same pull request. Functions that row-level security policies call can't be dropped, so keep theirs as they are.
- Versioned migrations never `create or replace` a function. `DatabaseFunctionsTest` and `DatabaseFunctionsIntegrationTest` fail otherwise, and fail any function in the schema that no `R__` file defines. The functions written before this rule are still in the older versioned migrations too; those files are history and never change.

[`demo_copy_account`](src/main/resources/db/migration/R__demo_functions.sql) copies only the tables it names in `copied`. A new table with `user_id` goes in `copied` or `not_copied`, or demo copies refuse to run and `DemoAccountsIntegrationTest` fails.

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

### How device data comes in (`sync`)

The phone reads Health Connect and sends batches. Each record is matched on its Health Connect id in `external_ref`: an unchanged version is skipped, a changed one updates what it became **in place** (so overrides pointing at it survive), and a deletion deletes it. Daily totals (steps, calories, distance, floors) come from Health Connect's own aggregates, which remove overlap between apps, keyed by type and date.

- **Steps, calories, distance, floors** become one device activity entry per day. Active calories are total minus basal where no app shares them (`ActiveEnergy`): the BMR record in force, else the engine's Estimated BMR. The working goes in the entry's assumptions.
- **Exercise** that overlaps a logged workout for at least half of the shorter one attaches to it (`OverlapRules.sameSession`); otherwise it's an activity entry.
- **Measurements** that match one logged by hand (same type, within the registry's tolerance, within `sync.measurementMergeMinutes`) merge with it instead of adding a second reading.
- **Sleep and heart rate** live in `sleep_session`, `hr_daily` and `hr_sample_day` (a day of raw samples packed into one sealed value, kept for `sync.hrRawRetentionDays`; the old row-per-sample `hr_sample` is read until it empties).
- A day's **effective** steps and active calories come from M4's `OverrideService.effective`, which applies overrides (FR-HIST-04) to the device entries.
- `DeviceSummaryService` gives daily sleep, heart-rate and hourly-steps summaries (`GET /api/v1/sync/daily`).
- `GetSyncStatusTool` is the `get_sync_status()` tool contract for the coach.

Device entries are written through `EntryService` (`LoggedEntries`), so they get source `HEALTH_CONNECT`, provenance precise and the app and device they came from. A batch's entry changes go in together, as a few changesets with origin sync, and its sleep sessions as one more (`SleepRevisionStore`), so a sync can be undone from the history. Entries have no columns for total calories, floors or how active calories were worked out, so those go in the entry's assumptions. `RegistryCheck` stops start-up if the registry names a measurement type `logging/measurement-types.yml` doesn't have.

Workouts and Estimated BMR are reached through the small interfaces in `sync/seams`, so sync doesn't depend on training or the engine. `training.TrainingWorkouts` and `stats.EngineEstimatedBmr` implement them, and tests use the real ones.

### How the engine gets its data

The engine never reads the database itself. `stats.SnapshotLoader` reads one user's data through interfaces in `stats.source`, works out each day's status (`engine.DayRules`), and runs `engine.EnergyModel` over the whole history. Only each day's sums from its entries are kept (below); everything else is worked out on every read, so a change to a setting, an entry or an override shows up everywhere straight away (FR-ENG-03).

**Day summaries.** Summing a day means reading every food and activity entry on it and decrypting each value, because values are sealed with the person's key and the database can't add them up (FR-KEY-01). So `stats.source.DaySummaries` keeps each day's sums in `day_summary`, one row per person per day, sealed like the entries, and the engine reads those: one small row per day rather than every entry since the account began.

- **Kept current by the database.** Triggers on `food_entry`, `activity_entry`, `workout_session`, `external_ref` and `override` mark a day whenever a row on it changes, whatever wrote it ([`V202612052330__day_summary.sql`](src/main/resources/db/migration/V202612052330__day_summary.sql), functions in [`R__day_summary_functions.sql`](src/main/resources/db/migration/R__day_summary_functions.sql)). A marked day, or one with no row yet, is summed from its entries on the next read and written back after that read commits, unless its stamp moved meanwhile.
- **Also stale:** rows of another `DaySummaries.VERSION`, and rows summed under other session types or another `activity.activeKcalSource` (a hash of both is sealed in each row). [`DaySummariesVersionTest`](src/test/java/app/relentless/stats/source/DaySummariesVersionTest.java) fails when a file that decides a day's sums changes, until you say whether `VERSION` goes up.
- **First read is the backfill.** An account's first read after this shipped sums its whole history once and keeps it, as every read did before; dormant accounts cost nothing.
- A manager's read (bound to a share) neither reads nor writes them. `relentless.stats.day-summaries=false` turns them off.

| Interface | Owner | Status |
|---|---|---|
| `DailyEntries`: day records, food and activity totals, measurements | Entries model (M4) | Done: `EntryTables` reads M4's tables, with M4's day statuses. Overrides (FR-HIST-04) apply once they're stored |
| `MetricProvider`: heart rate, sleep, training volume | Device data (M5), training (M7) | Those metrics report `available: false` |
| `DerivedTargets`: target lines and macro targets | Context (M3) | No targets |

Every figure reports `coverage`, `provenanceMix` and `paramsHash`, the engine parameter set it used (FR-ENG-04). Engine parameters are settings in `settings/defaults.yml`; the engine has no defaults of its own.

The engine's tests include jqwik properties and a regression fixture, [`engine/sheet-sparse-logging.csv`](src/test/resources/engine/sheet-sparse-logging.csv), shaped like the old sheet's sparse-logging collapse. The script beside it regenerates it.
### How the coach works

A coaching run starts with a quick check (consent to AI processing, the monthly budget, and no other run of the same output in progress), which answers 403, 429 or 409 straight away. The output is then recorded as being written, and the run happens off the request thread:

1. **The prompt** (SPEC §6.3) is the task's base instructions, then the user's profile and their active context sections in the task's scope, wrapped as data, with the cache breakpoint on that block. The local time and the period covered go in a system message after it, so the cached part stays the same.
2. **The loop** (`CoachAgent`) streams each answer, records the call, runs the tools Claude asks for and sends everything back unchanged, thinking blocks included.
3. **Tools** are `CoachTool`s. The ones other milestones provide (stats, days, training, sync status) are stand-ins from [`coach/pending-tools.yml`](src/main/resources/coach/pending-tools.yml) that answer "not connected yet" until a real tool of the same name replaces them. A citable tool's result gets a reference id (`s1`, `s2`…), which the text cites and the app opens.
4. **Checks.** `ReportMarkup` finds every figure without a citation. If there are any, the coach is asked once to fix them; anything still uncited is kept in `uncitedFigures` for the app to mark. A required chart is added if the coach left it out, and a warning sign in what the user wrote always gets an alert.

The coach's loop is a stand-in for M4's agent loop and tool registry. When those land, coaching runs on them instead.

**In tests**, `CoachTestConfig` replaces Claude with `RecordedClaudeGateway`, which plays back Messages API responses from `src/test/resources/coach/recorded/`. It also adds fixture tools that answer from `src/test/resources/coach/fixtures/`. No test calls Claude.

### Profile data set (temporary)

A testing tool, not a product feature (feedback item O3). It keeps the owner's profile, context sections, checklists, confirmed targets and interviews as one versioned JSON file, so a schema wipe, a fresh database or a new account (such as one made with Google sign-in) never means doing the interviews again.

- **Where the file lives.** On the phone, never in this repo: Profile → Data & privacy → Testing tools → **Save my profile data set** hands it to the share sheet (save it to Drive or Files). Sensitive text is in the clear in the file, as in the full export, because it's the person's own copy. Never commit one, including as a test fixture.
- **Loading it.** Sign in to the account it should go into, then **Load a profile data set** and pick the file. It goes into the signed-in account only, so nobody can load into an account they can't sign in to, and no admin role is needed. Each section in the file replaces that account's section of the same type as a new version (the old text stays in the history), checklist statuses and your own items are added, confirmed targets and interviews are added once. Loading the same file again changes nothing. The account needs health-data consent first.
- **API.** `POST /api/v1/me/dataset/export` and `POST /api/v1/me/dataset/import`, in `app.relentless.dataset`. Both are recorded in the audit log.
- **Versions.** The file has `formatVersion`. When `ProfileDataSet`, a type inside it or the interview state changes shape, `ProfileDataSetShapeTest` fails: raise `DataSetMigrations.CURRENT`, add a step that rewrites files of the old format, and add `src/test/resources/dataset/format-N.json` (made-up data) and `format-N.shape.txt`. Older files are brought up to date when loaded. Database migrations alone need no step, because the file is loaded through the services.
- **Switches.** API: `relentless.dataset.enabled` (env `DATASET_TOOL_ENABLED`, on by default); off means the endpoints aren't there. App: `TESTING_TOOLS`, which `tool/build_phone_apk.sh` sets to true.
- **Removing it.** Delete `app.relentless.dataset` and its tests and `src/test/resources/dataset/`, the `import...Bound` methods marked "profile data set" in `ContextService`, `CoverageService`, `TargetService` and `InterviewService`, `DATASET_IMPORTED` in `AuditAction`, and `relentless.dataset` in `application.yml`. In the app, delete `lib/features/privacy/profile_data_set.dart`, the Testing tools card in `data_privacy_screen.dart`, the `dataSet*` and `testingToolsHeading` strings, their tests and fake handlers, and the `TESTING_TOOLS` lines in `tool/build_phone_apk.sh`. Then regenerate `openapi.json` and the client, and delete this section.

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

Set `ANTHROPIC_API_KEY` before starting the API to use the AI features. Without it, the app still starts, because the client is only created when it's first used; AI calls then fail politely.

## How the AI core works

Claude is called only from the backend, through `ClaudeGateway` (the official Java SDK). The agent loop runs in the app, so every tool and all health data stay here (SPEC §6.1, D4).

- **Tasks and models.** Each task (`assistant`, `photo`, `backfill`, …) has a model, an effort level, an escalation model, a context scope, an output limit and a timeout. The defaults live in `ai/tasks.yml`, and each person can change them. Models and their prices live in `ai/models.yml`, so adding a model is a config change. The catalogue is checked against Anthropic's Models API after start-up.
- **Prompts** are assembled from the most stable parts to the most changeable (§6.3):
  1. the task's tools, sorted by name;
  2. the base instructions ([`ai/prompts/`](src/main/resources/ai/prompts)) and then the person's in-scope context (marked as data, never instructions), ending in the cache breakpoint;
  3. the conversation, then a mid-conversation system message with the local time and the day's status.

  No email or ids go to Claude, and a name goes only if the person set a preferred name.
- **The loop** checks the stop reason on every response. A refusal or a cut-off answer is retried once on the escalation model, and so is a turn where Claude calls `escalate` or two tool inputs fail validation (FR-AI-03). Sonnet and Opus also use Anthropic's server-side refusal fallback; Haiku has none.
- **Tools** are beans implementing `AiTool`. Each call runs in its own transaction bound to the user, with an idempotency key, so a retried loop never logs twice (§6.6). `ask_user` and confirmations pause the loop, and the person's answer becomes the tool's result.
- **Conversations** keep every message exactly as returned, thinking blocks included, and never edit them. A very long one continues in a new conversation seeded with a summary (§6.5).
- **Usage.** Every call is written to `usage_ledger`, with its tokens and an estimated A$ cost (§6.8). `UsageLedger` gives month-to-date spend and use by task for the budget and usage screen (M8). Before each call the loop asks any `BudgetGuard` bean whether the person's AI use is paused.

- **Photos** for the `photo` task (`POST /api/v1/conversations/{id}/photos`) are re-encoded as small JPEGs without metadata and held in memory for 30 minutes; the conversation stores a placeholder, so photos are never stored (§9.2).
- **Evaluations.** [`evals/`](../evals) holds cases with reference ranges, and a runner that compares models on them. It calls Claude, so it runs only on request (`evals/README.md`).

Tests never call Claude: `RecordedClaude` replays recorded API responses from `src/test/resources/ai/recorded/`.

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
- **The phone's recorded answers.** `PhoneFixturesIntegrationTest` (account, About you, the Log), `TrainingPhoneFixturesIntegrationTest` (a training block and a live session) and `StatsPhoneFixturesIntegrationTest` (Today, Trends and Show the working over the sheet-shaped history, with the clock pinned the morning after it) send made-up accounts through the API and compare what it answers with the recordings the phone's test fakes are built from (`mobile/test/fixtures/api/`, mobile README "Tests and checks"). When the API changes on purpose it fails: run `tool/record_api_fixtures.sh`, then the phone tests, and commit both.

CI also runs the **complexity budget**, which `./mvnw verify` doesn't: no method in `src/main/java` may go over CCN 15 or 100 lines of code unless [complexity_budget.txt](complexity_budget.txt) lists it, and a listed one may not grow (`tool/complexity_gate.py backend`, measured with lizard). When one fails, split the method. The list only shrinks; `tool/complexity_gate.py backend --update` takes off the lines of methods now within the limits. `tool/check.sh` runs it too when lizard is installed (`pipx install lizard==1.26.1`).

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

Two switches for "your key" (SPEC §4.23, FR-KEY-14), both off unless set to `true`:

- `SEAL_HEALTH_VALUES` encrypts health values with each person's key as they're written (`@Sealed` columns), and the ones still waiting when that person next signs in or renews their session. Once anyone has gone Private it must stay on.
- `PRIVATE_CUSTODY_OFFERED` lets people choose Private custody. It needs `SEAL_HEALTH_VALUES`.

Which columns are encrypted is listed in [`column-classes.txt`](src/test/resources/keys/column-classes.txt), and `ColumnClassesIntegrationTest` fails for a new column until it's listed there.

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

### The after-deploy check account

After each deploy, the **After deploy** workflow signs in to prod as a made-up account, reads Today, and checks the database, field encryption and the AI service (through the Models API, which costs nothing). A failure opens a GitHub issue; nothing is rolled back (TEST-STRATEGY §5.7). The account signs in with a password, holds no data, and has agreed to the terms, privacy and health data only, never to AI processing, so the check can't call Claude.

Make it once from your Mac, like an invite. The password is printed once:

```bash
DB_URL_APP="$(gcloud secrets versions access latest --secret=db-url-app --project=relentless-prod-4f56)" java -jar target/relentless-api.jar --make-check-account
```

Then, in GitHub, add two repository secrets (**Settings → Secrets and variables → Actions**): `CHECK_ACCOUNT_EMAIL` (`deploy-check@relentless.invalid`) and `CHECK_ACCOUNT_PASSWORD` (the printed password). Running the command again gives the account a new password. Until the secrets exist, the workflow does nothing. The account shows up in the admin console's people list as one more member.

### The admin role

The admin console (SPEC §4.22) is for accounts with the admin role. Nothing in the API or the apps can give it: the operator runs a database function as the owner role, and every grant and removal is audited. The database URL goes straight from Secret Manager into the container's environment and is never printed. Put the account's email in place of `you@example.com`:

```bash
docker run --rm -e DB_URL="$(gcloud secrets versions access latest --secret=db-url-migrator --project=relentless-prod-4f56)" postgres:18-alpine sh -c 'psql "$DB_URL" -c "select app.grant_admin('"'"'you@example.com'"'"')"'
```

It prints `Member N is now an admin`. `app.revoke_admin('…')` takes the role away, and it works at once: the API checks the role in the database on every admin request, and each `admin_*` function checks it again. The console's figures come only from those functions, which return counts, tokens, durations and costs by label, never ids, emails or health data (FR-ADM-02).

### Whose reports are actioned

The investigation (SPEC FR-ADM-19, D71) fixes a report straight away only when its sender is an admin or has been given this permission; anyone else's is reviewed, and the fix waits for the owner's yes. Give it the same way as the admin role:

```bash
docker run --rm -e DB_URL="$(gcloud secrets versions access latest --secret=db-url-migrator --project=relentless-prod-4f56)" postgres:18-alpine sh -c 'psql "$DB_URL" -c "select app.grant_feedback_actioner('"'"'you@example.com'"'"')"'
```

`app.revoke_feedback_actioner('…')` takes it away. Both are audited. A demo account never has it.

### Stopping old app builds

The phone and watch apps ask `GET /api/v1/app/version` whether their build is up to date (SPEC §4.29, D79). A build behind the latest gets a nudge to update; one below the minimum is stopped until it's updated. Build numbers are the APK's versionCode (minutes since 1970, shown after the `+` on the build label).

- **The latest** comes from `relentless-version.json` on the `latest-android` release, which `tool/build_phone_apk.sh --publish` uploads with the APKs. Nothing to set.
- **The minimum** is the larger of two: `relentless.app-versions.floors.android` (and `wear`) in `application.yml`, and the one set under **App versions** in the admin console. When a server change can't work with older builds, note it in its pull request; once its APK is published, press **Require the latest** in the console, which takes effect within a minute with no release. Then, to keep it if the table is ever reset, raise the floor in `application.yml` to that build in a later pull request. The console refuses a build newer than the latest published one, and every change is audited.

The server never refuses an old build's requests itself, so nothing waiting on a phone is lost.

### Managers

A manager, such as a personal trainer, sees what people choose to share with them, read-only (SPEC §4.26). Like the admin role, nothing in the API or the apps can give it. There are two ways, and both are audited:

- **A manager invite.** The account made with it is a manager. Mint one as any invite, adding `--manager`:

  ```bash
  java -jar relentless-api.jar --spring.profiles.active=cli --mint-invite --manager
  ```

- **An existing account**, by its email, with the name and title people will see, and how many new accounts each of their codes may let in (20 if left out):

  ```bash
  docker run --rm -e DB_URL="$(gcloud secrets versions access latest --secret=db-url-migrator --project=relentless-prod-4f56)" postgres:18-alpine sh -c 'psql "$DB_URL" -c "select app.grant_manager('"'"'you@example.com'"'"', '"'"'Their name'"'"', '"'"'Personal trainer'"'"')"'
  ```

`app.revoke_manager('…')` takes the role away, ends every share at once and deletes the codes; who joined with them stays counted (FR-SHR-10). Sharing is behind `SHARING_ENABLED` until its slices are done: off, every sharing and People route answers 404.

How it's kept to what was shared: a manager reads a person through `/api/v1/people/{shareId}/…` only. Each request binds the transaction to the person, checks in that transaction that the share is live and the manager's, and reads only the session types of the shared categories (`PersonReader`, `training.SharedTraining`). Every look is recorded in `share_view`, which the person sees. Answers are `PersonApi` types built for the manager, never the person's own (`PersonService` maps to them), so nothing such as calories, notes or bodyweight rides along. Without body measurements shared, an exercise that counts bodyweight shows its entered load and reps, and its volume is left out of every figure (`bodyweightLeftOut`). Goals come along only when their metric reads shared data alone (`SharedGoals`). `SharingIntegrationTest` holds the list of every field a People answer may carry, and checks that each People route reaches only People and Person types.

### Fast cold starts

The service scales to zero, so the first request after a quiet spell waits for start-up. The image keeps this short:

- The jar is extracted rather than run as a nested jar.
- The Docker build does a training run that writes a Java AOT cache (`-XX:AOTCache`). Classes are then pre-loaded and pre-linked at start-up.
- The Anthropic client is created lazily, on first use.
- Cloud Run's startup CPU boost gives extra CPU while the app starts.

Global lazy initialisation is deliberately off. It would only move the work to the first request, which is the one that's waiting.
