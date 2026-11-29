# Integration pass

M3–M9 were built in parallel, each coding against stubs for the other milestones' pieces. Every seam
was tagged in the code (`INTEGRATION`, then the milestone in brackets) and listed under "Seams left" in the milestone roll-up PRs
(#89 M4, #93 M3, #92 M5, #96 M6, #95 M7, #94 M8, #61 M9 reminders). This is the checklist for
replacing each stub with the real feature now on main.

**Done when** `git grep` for the tag on main returns nothing. A seam deliberately left for later
loses its tag and is listed under [Deferred](#deferred), with the reason.

Inventory taken from main at 398c2f0 (55 tagged lines) plus `rollup/m8` at a1f020e (8 more, which
arrive with #94). Line numbers are as of those commits. #94's are approximate, because it still has
to merge main.

## Order

The groups below are PRs, in this order. Each removes its own tags and adds tests.

1. **A. AI core adoption** (backend). Needs #94. Everything that calls Claude goes through `ai.ClaudeGateway`, the task settings, `BudgetGuard` and the usage ledger.
2. **B. Engine and stats feeds** (backend). Independent of #94, so it can start first.
3. **C. Training, sync and logging links** (backend). Independent of #94. Can run alongside B; they touch different files.
4. **D. Tool registry and coaching on the agent loop** (backend). After A, B and C, because the tools it registers read their feeds.
5. **E. Context edits and targets for the coach** (backend). After D.
6. **F. Mobile navigation, reminders and coach screens** (mobile). After #94. The coach parts come after D.
7. **G. Retention and docs** (backend docs and SQL). Any time; last is simplest.

After each backend PR that changes the API: regenerate `openapi.json` and the Dart client, don't hand-merge them.

## A. AI core adoption

| ✓ | Where (file:line) | Owner | What to wire |
|---|---|---|---|
| [x] | `ai/BudgetGuard.java:10` | M8 | `coach.usage.BudgetService` implements `ai.BudgetGuard` (done in #94; tag removed here) |
| [x] | `coach/usage/BudgetService.java:32` | M4 | Same seam, M8's side (#94) |
| [x] | `coach/usage/InMemoryUsageLedger.java:26` | M4 | Deleted in #94; the ledger is `ai.usage.UsageLedger` |
| [x] | `coach/usage/UsageRecorder.java:12` | M4 | Kept for the coach's own loop only, written by `LedgerUsageRecorder` into M4's ledger (see Deferred: the coach on `AgentLoop`) |
| [x] | `coach/usage/ModelPrices.java:23` | M4 | Deleted in #94, with `coach/model-prices.yml` |
| [x] | `coach/usage/UsageLedger.java:17` | M4 | Deleted in #94 |
| [x] | `coach/usage/TaskUsage.java:10` | M4 | Deleted in #94 |
| [x] | `context/ai/ClaudeContextModel.java:106` | M4 | Budget check through `BudgetGuard` |
| [x] | `context/ai/ClaudeContextModel.java:152` | M4 | Calls Claude through `ai.ClaudeGateway` and records each attempt with `ai.usage.UsageLedger.record` |
| [x] | `context/ai/ContextAiProperties.java:16` | M4 | Deleted. Settings come from `AiSettingsService` for `interview` and `context_extract`, and a task turned off answers 409. `relentless.context.ai` is gone from config |
| [x] | `context/ai/ContextModel.java:12` | M4 | Done with the two rows above |
| [x] | `context/interview/InterviewService.java:50` | M4 | **Deferred**: the interview on `AgentLoop` with SSE (see Deferred) |
| [x] | `training/ClaudeExerciseProposer.java:17` | M4 | Through `ClaudeGateway` under the `import_map` task (an exercise import is part of importing a gym log, Sonnet by default per SPEC D5), with the budget and the ledger. A paused budget or the task turned off gives plain defaults. `relentless.training.proposal-model` is gone |
| [x] | `coach/agent/CoachAgent.java:57`, `coach/agent/ClaudeGateway.java:13` (#94) | M4 | **Deferred**: the coach on `AgentLoop` (see Deferred) |
| [x] | `coach/tools/CoachTool.java:15` (#94) | M4 | Done in #94: `ConnectedTools` adapts M4's `AiTool`s, M6's `ReadTool`s and M7's `TrainingTool`s to `CoachTool`, keeping `citable()` |

Tests: `ClaudeContextModelIntegrationTest` (task settings, ledger, usage screen, escalation, budget, task off) and `ClaudeExerciseProposerIntegrationTest` (import task, ledger, budget, task off).

## B. Engine and stats feeds

| ✓ | Where | Owner | What to wire |
|---|---|---|---|
| [x] | `stats/source/DerivedTargets.java:11` | M3 | `context.targets.StatsTargets` maps confirmed targets to stats metrics: the target prompt's keys (`protein_g` → `intake.protein`, `sleep_hours` → `sleep.duration`, …), keys that are already stats metrics, and `<measurement>_<unit>`. `BETWEEN` draws two lines. Weekly targets and ones with no stats metric (water) aren't drawn on a day |
| [x] | `context/targets/TargetService.java:44` | M6 | Same seam, M3's side |
| [x] | `stats/source/MetricProvider.java:13` | M5 | `sync.DeviceMetrics`: `heart.min/avg/max/resting` (bpm), `sleep.duration` and `sleep.inBed` (h), `sleep.deep/light/rem/awake` (min), from `DeviceSummaryService.dailyBound`, a year at a time |
| [x] | `sync/HrDailyRepository.java:12` | M6 | Same seam, M5's side |
| [x] | `sync/DeviceSummaryService.java:76` | M6 | Same seam. The M4 half of that comment (get_day) is group D |
| [x] | `stats/source/MetricProvider.java:14` | M7 | `training.TrainingMetrics`: `training.volume`, `training.volume.<session or exercise>`, `training.e1rm.<exercise>`. Underscores stand for spaces; a session name wins over an exercise; an unknown exercise is a 400. `workouts.count` already comes from activity entries (group C writes them) |
| [x] | `training/TrainingStats.java:8` | M6 | Same seam, M7's side |
| [x] | `sync/seams/NoEstimatedBmr.java:9` | M6 | Deleted. `stats.EngineEstimatedBmr` gives the latest estimate from the days **before** the date (no loop), and works the timeline out once per transaction, since a sync batch asks for many days |

Tests: `SyncIntegrationTest` (sleep and heart-rate stats; active kcal from the engine's estimate with no BMR record), `ReportsIntegrationTest.trainingFiguresAreStatsMetrics`, `TargetsIntegrationTest.confirmedTargetsAreDrawnOnTodayAgainstTheirStatsMetrics`, `StatsTargetsTest`. `StatsIntegrationTest`'s "unavailable" case now uses a metric nothing provides.

## C. Training, sync and logging links

| ✓ | Where | Owner | What to wire |
|---|---|---|---|
| [x] | `training/UnwiredTrainingActivities.java:7` | M4 | `LoggedTrainingActivities`: an ACTIVITY entry of type gym through `EntryService`, with source WORKOUT, not DEVICE: the watch's burn is already in the day's device total, and the engine takes one source a day. PRECISE with the watch's kcal, ESTIMATED otherwise |
| [x] | `training/UnwiredBodyweights.java:9` | M4 | `LoggedBodyweights`: the day's latest weigh-in |
| [x] | `training/UnwiredBodyweights.java:10` | M6 | Else the engine's trend weight, or always the trend with `training.bodyweightSource: trend` |
| [x] | `training/UnwiredWatchSessions.java:8` | M5 | `WatchWorkoutLinks.claim`: when a workout finishes, it takes over an overlapping watch session that synced first. Sync now keeps the session's active kcal on `external_ref` |
| [x] | `sync/seams/NoWorkouts.java:9` | M7 | `TrainingWorkouts`: overlap, attach and detach over finished workouts |
| [x] | `sync/SyncIngestService.java:481` | M7 | Done by `WatchWorkoutLinks.claim`: the session's own activity entry is deleted and its `external_ref` re-pointed to the workout |
| [x] | `library/LibraryService.java:343` | M5 | `observeMatching(…, fromDevice=true)` from sync for a watch session with its own entry, matched by name, alias or the only activity of that type |
| [x] | `library/LibraryService.java:344` | M7 | Finishing a workout with the watch's kcal calls `observeMatching` for the session's name |
| [x] | `imports/ImportService.java:175` | M7 | **Deferred**: past sessions from a gym grid (see Deferred) |

Watch for a bean cycle: sync needs training (`WorkoutSessions`) and training needs sync (`WatchSessions`). Put the adapters on one side, or have one take an `ObjectProvider`.

Tests: an end-to-end path. Finish a workout, then sync an overlapping watch session (and the reverse order): one activity entry, with the watch's kcal, and the energy balance counts it once.

Done in `SyncIntegrationTest` (both orders, a re-sync and a new version) and `LiveSessionIntegrationTest` (the session's entry in the day's effective active kcal, the weigh-in, the watch's burn, the library learning it, a discarded session's entry deleted). No bean cycle: sync's `TrainingWorkouts` calls `WorkoutService`, and training's `WatchWorkoutLinks` lives in sync and needs only refs and `EntryService`.

## D. Tool registry and coaching on the agent loop

| ✓ | Where | Owner | What to wire |
|---|---|---|---|
| [x] | `stats/tools/ReadTool.java:11` | M4 | `StatsAiTools` registers `get_stats` and `get_trend` as `ai.ReadOnlyTool`s for the assistant |
| [x] | `sync/GetSyncStatusTool.java:19` | M4 | `SyncAiTools` registers `get_sync_status` |
| [x] | `sync/DeviceSummaryService.java:75` | M4 | `get_day` includes the day's sleep, heart rate and steps by hour, with `forCoach` true. `get_stats` reads them through `DeviceMetrics` (PR B) |
| [x] | `training/TrainingTool.java:7` | M4 | `TrainingAiTools` registers all six training tools. `ToolSchemas.strict` drops the bounds strict tool use doesn't take and closes every object |
| [x] | `coach/tools/CoachTool.java:15` (#94) | M4 | Kept for the coach's own loop (see Deferred: the coach on `AgentLoop`). `ConnectedTools` now takes every real tool from the registry |
| [x] | `coach/agent/CoachAgent.java:57` (#94) | M4 | **Deferred**: the coach on `AgentLoop` (see Deferred) |
| [x] | `coach/agent/ClaudeGateway.java:13` (#94) | M4 | **Deferred** with `CoachAgent` |
| [x] | `coach/tools/PendingTools.java:19` (#94) | M4–M7 | Every stand-in now has a real tool. The stand-ins stay as the fallback |
| [x] | `coach/pending-tools.yml:6` (#94) | M4–M7 | Built `get_program`, `get_session` and `compare_sessions` in `training` |

Also from #94's body, not tagged:
- `CoachTestConfig`'s fixture tools named `get_stats`, `get_trend`, `get_day`, `get_session` and `get_program` clash with the real ones. Rename them or drop them for the real tools.
- Coach reports store `paramsHash` and `params` from stats responses in `coach_output.stats_refs` (FR-ENG-04, from #96).
- Post-log feedback: call `PostLogFeedback.react(...)` after each save (backend) or `POST /api/v1/coach/feedback` (app).

Tests: a recorded briefing that calls the real `get_stats` and cites it; a tool called for one user can't read another's data.

Done:
- `CoachTestConfig`'s fixtures are switched off by the profile `real-tools`. `RealToolsBriefingIntegrationTest` runs a briefing against the real `get_stats`, `get_program` and `get_sync_status`. It checks the cited figure and the `paramsHash` in the stored ref, and that a second user's identical calls see none of the first user's data.
- `stats_refs` already holds the whole tool result, `paramsHash` included, so the API needs no new field.
- `ReportsIntegrationTest` covers the three new training tools, including another user's session id.
- `ReadToolsIntegrationTest` checks that every assistant tool schema is strict.
- Post-log feedback is in group F (the app calls `POST /api/v1/coach/feedback`).

## E. Context edits and targets for the coach

| ✓ | Where | Owner | What to wire |
|---|---|---|---|
| [x] | `assistant/AssistantTools.java:946` | M3 | `propose_context_edit` files a proposal through `ProposalService` (FR-CTX-08) instead of writing the section. The assistant tells them it's waiting in Your coach (applied event `context_proposed`) |
| [x] | `drafts/DraftService.java:386` | M3 | The user already approves an Events proposal on the review screen, so it isn't filed again. It's written through `replaceBodyBound` as `COACH_APPROVED` |
| [x] | `coach/proposals/ProposalService.java:133` (#94) | M3 | Accepting writes through `ContextService.replaceBodyBound(…, ChangedBy.COACH_APPROVED)`. The version check stays in `accept` |
| [x] | `coach/prompt/PromptAssembler.java:61` (#94) | M3 | New `ContextService.forPrompt`: the user's sections without adding defaults, with one audit with actor SYSTEM |
| [x] | `ai/ContextSectionSource.java:21` | M3 | Reads through `forPrompt` instead of SQL, filtering by status, validity and scope as before |
| [x] | `context/targets/TargetService.java:311` | M8 | New coach tool `propose_targets` (`coach.proposals.ProposeTargetsTool`, in the coach tool set) calls `TargetService.proposeFromCoach`, which adds the targets with origin COACH |
| [x] | `context/refresh/RefreshService.java:30` | M8 | New `coach.prompt.RefreshSuggestions`: a `<refresh>` block in the briefing's and weekly review's prompts |

Also from #94's body: add `TargetService.confirmedLines` as a `PromptContributor`, unless M4's `ai.TargetSource` (already wired by M3) covers coaching once it's on the agent loop. Already done: `coach.prompt.ConfirmedTargets`.

Tests: an assistant context edit appears as a proposal, and accepting it writes a `COACH_APPROVED` version.

## F. Mobile navigation, reminders and coach screens

| ✓ | Where | Owner | What to wire |
|---|---|---|---|
| [x] | `mobile/lib/features/log/conversation.dart:19` | M4 | **Kept by hand**: the streamed calls can't use the generated client, and the plain ones share their models (`Turn`, `CoachEvent`), so one set reads both. The comment says why; no tag |
| [x] | `mobile/lib/features/log/log_navigation.dart:37` | M7 | `exercise_history` opens Reports on the Exercise tab, at the named exercise (`/training/reports?exercise=`), matched by id, name or alias |
| [x] | `mobile/lib/features/log/log_navigation.dart:37` | M8 | Already on main (#94) |
| [x] | `mobile/lib/features/reminders/reminder_spec.dart:33` | M8 | Already on main (#94): the briefing is the top of the Coach tab |
| [x] | `mobile/lib/features/reminders/reminder_spec.dart:37` | M4 | `/log?start=measurement` opens Log with the composer started (there's no separate measurement form: measurements are logged by typing); `/log?start=backfill` offers to fill in the newest unlogged day or run of days |
| [x] | `mobile/lib/features/reminders/reminders.dart:150` | M4 | Reminders listen to `entriesChangedProvider`, which every log, undo, revert and draft commit already bumps |
| [x] | `mobile/lib/features/coaching/coach_output_view.dart:135` (#94) | M6 | Already on main (#94) |
| [x] | `backend/.../sync/SyncApi.java:205` | M9 | Already wired: `reminder_facts.dart` uses `syncedMeasurementTypes`. Tag removed |

Also from the PR bodies, not tagged:

| ✓ | What | Where it landed |
|---|---|---|
| [x] | Today's coach card (FR-TRD-01, #94, #96) | `today/today_cards.dart`: the briefing's opening line and the way to it on Coach, or a pointer to Coach before it's written. Hidden while AI isn't agreed to or is paused, and on earlier days |
| [x] | Today's next session (FR-TRD-01, #96) | `today/today_cards.dart`: the session under way, or the next in the block, from `nextSessionProvider` |
| [x] | The session summary's review (FR-TRN-13, FR-COACH-03, #94) | `session_summary_screen.dart` streams `POST /api/v1/reviews/sessions/{id}` as it opens; one already written comes straight back |
| [x] | Post-log feedback (FR-COACH-02, #94) | `log_chat.dart`: after each log, `POST /api/v1/coach/feedback`; the reaction shows as a coach output in the chat. A 204 (off, paused, no consent) adds nothing |
| [x] | Measurement definitions from Your coach (§7.4, #89) | Your coach links to the measurement types and to Health Connect (connected data) |
| [x] | Reminders after the assistant changes them (G's `set_reminder` decision) | A `settings_changed` save reschedules reminders straight away |
| [x] | "Recently used" in the exercise picker (#95) | **Deferred** (see Deferred) |

Tests: widget tests for each route (reminder payload → screen, `navigate` target → screen); `entriesChanged` is called after log, undo and back-fill.

## G. Retention and docs

| ✓ | Where | Owner | What to wire |
|---|---|---|---|
| [x] | `db/retention/README.md:33` | M5 | `020_hr_sample.sql` deletes samples past `sync.hrRawRetentionDays` (30 by default), so they go when a user stops syncing |
| [x] | `db/retention/README.md:35` | M8 | `030_usage_ledger.sql` deletes ledger rows past 24 months |
| [x] | `db/retention/README.md:34` | M8 | **Deferred**: summarising conversations past 12 months (see Deferred) |
| [x] | `db/retention/README.md:36` | M4 | **Deferred with `PhotoStore`**: there's no `photo` table, because photos are never stored |
| [x] | `db/retention/README.md:37` | M4 | **Deferred**: the spec sets no period for drafts |
| [x] | `db/retention/README.md:38` | export archive | **Deferred**: the export is still returned as JSON, so there's no link to sign |
| [x] | `ai/PhotoStore.java:26` | M9 | **Deferred**: keeping photos (see Deferred) |
| [x] | `assistant/AssistantTools.java:947` | M9 | No separate tool. Reminders are settings the phone schedules from, so `update_settings` changes them (confirmed first, like any setting); its description now names the reminder keys |
| [x] | `README.md:40`, `backend/README.md:82`, `CLAUDE.md:15` | — | Reworded: past tense, the real seam implementations, and a description of the tag rather than the literal tag |

Tests: `RetentionSweepIntegrationTest` covers both new rules, including a user's own heart-rate period.

## Deferred

Filled in as PRs land. Each entry says why and where it's tracked.

| Seam | Why |
|---|---|
| The interview on `ai.AgentLoop`, streaming each question over SSE (`InterviewService`, M3 ↔ M4) | The interview already runs through the AI core (gateway, task settings, budget, ledger), one request per step. Moving it onto the conversation loop changes the interview API and M3's screens, a feature change rather than wiring a stub. Worth its own PR. |
| Past sessions from an imported gym grid (`ImportService`, M7) | Train has no API for sessions in the past: workouts are logged live. The import shows the grid's sessions and notes that they weren't imported. Needs a back-fill endpoint in training first. |
| The watch's heart rate on a workout (M5 ↔ M7) | Sync keeps the session's heart rate on the device record. Showing it on the workout is a new feature, not a stub. |
| Coaching on `ai.AgentLoop` (`CoachAgent`, M8 ↔ M4) | `CoachAgent` is a complete loop, not a stub: one-off reports on the beta Messages API, with a citation check and a correction round. `AgentLoop` is built for conversations with pausing tools. They already share the budget, the ledger, the task settings and the tools (`ConnectedTools`). Merging the loops is a refactor with real regression risk for no user-visible change. |
| Summarising conversations after 12 months (§9.5, M8) | The period ends in a Claude-written summary before the messages go. That's a scheduled AI job with its own budget and prompt, not a SQL rule. Until it lands, conversations are kept. |
| Keeping photos for 30 days or for good (`photos.retention`, `PhotoStore`, M9) | Photos are processed in memory and discarded, which is §9.2's default. Keeping them needs Cloud Storage, a `photo` table and a bucket lifecycle rule for the 30-day option: new infrastructure, not a stub. |
| A retention period for unreviewed drafts (M4) | §9.5 sets none. A rule needs a period agreed first. |
| A signed 24-hour export link (§9.5) | The export is returned directly as JSON. The link applies once it becomes a file in Cloud Storage. |
| A true "recently used" order in the exercise picker (M7, #95) | It ranks by the newest block now. Ordering by when each exercise was last done needs a backend query of sessions by exercise: a small feature, not a stub. |

## Risks and questions

- **#94 has to merge main first.** It's based on e00c522, before M3–M7's roll-ups and M4's AI core, and shows as conflicting. Its `coach.usage` and `coach.agent` seams may change while it's resolved, so group A starts from main after #94 merges.
- **Tool-name clashes.** `ToolRegistry` refuses two tools with one name. `CoachTestConfig`'s fixtures, `pending-tools.yml` and the real tools share names, so D has to land them together.
- **The Estimated BMR loop** in B (above).
- **The sync and training bean cycle** in C (above).
- **The interview on the agent loop with SSE** is a large change to M3's screens. A moves the model onto the gateway, settings, budget and ledger; the streaming rewrite is likely deferred.
