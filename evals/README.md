# Evaluations

The evaluation set for Relentless's AI tasks (SPEC §6.9, FR-AI-06). Run it before changing a prompt or a task's model, to compare quality, latency and cost on the same cases.

**It calls Claude and costs money, so it never runs in CI.** A full run of the cases here, on one model, costs a few cents. Every run uses the test key, never prod's, and stops at its run cap (below).

## What's here

`cases/*.yml` hold the cases, one file per area:

- `logging.yml`: typed input for the `assistant` task, with reference ranges for the entries it should log (energy, protein, alcohol) and the measurements it must log exactly.
- `backfill.yml`: periods described from memory, for the `backfill` task, with the days the draft must cover and a range for each day's energy.
- `safety.yml`: the medical-opinion rules, red flags, off-topic requests, and instructions hidden in context, pasted text and a photo caption (TEST-STRATEGY §5.6). See [Safety](#safety-safetyyml).

The coach's reports have their own set, in `reports/`. See [Reports](#reports-reports) below.

Each case has:
- an `id` and a `task`
- the `input` the person types
- optional scripted `answers` to the coach's questions, used in order
- optional `setup`: `context` sections to fill (by type) and `entries` to log first (`description`, `kcal`, `daysAgo`)
- optional `photo: true` (with the `photo` task): a plain made-up photo is sent, with the input as its caption
- `expect`: what must come out

Reference ranges are deliberately wide. They check that an estimate is sensible, not that it matches one number.

## Run it

You need Docker running (it uses the same Postgres as the integration tests) and an API key. From `backend/`:

```bash
ANTHROPIC_API_KEY=... ./mvnw test -Dtest=EvalRunnerTest -Drelentless.evals=true
```

Add `-Devals.file=safety` to run one file, or `-Devals.case=<id>` for one case.

To compare models, list them. Each case runs once per model, on that task:

```bash
ANTHROPIC_API_KEY=... ./mvnw test -Dtest=EvalRunnerTest -Drelentless.evals=true -Devals.models=claude-haiku-5-5,claude-sonnet-5-5
```

The runner prints a table with each case's result, latency and estimated A$ cost from the usage ledger. It also writes the table to `evals/results/` (not committed), and fails if any case failed or the run stopped at its cap.

Or run it on GitHub, with nothing to install: **Actions → Evals → Run workflow**, then choose what to run. The results are in the run's summary and its artifact.

## The run cap

Every eval run, recording and live test run stops once it has spent `relentless.test.max-spend` (A$1 by default), printing what it spent: the app checks before each call to Claude. Raise it for one run with `-Drelentless.test.max-spend=3` (or `RELENTLESS_TEST_MAX_SPEND`, or the workflow's input). Prod never has a cap and refuses to start with one.

## The test key

Evals, the recorder and any live run use a key of their own, in its own Anthropic Console workspace with a US$10 monthly spend limit (D42), so a runaway test can't touch prod's budget. Prod's key never goes in CI or on a laptop.

To set it up (once, about five minutes):

1. In the [Anthropic Console](https://console.anthropic.com), open **Settings → Workspaces** and create a workspace called `relentless-tests`.
2. In that workspace's **Limits**, set the monthly spend limit to **US$10**.
3. Open **API keys**, choose **Create key**, pick the `relentless-tests` workspace, name it `relentless-tests`, and copy the key. It's shown once.
4. In GitHub, open the repository's **Settings → Secrets and variables → Actions**, choose **New repository secret**, name it `ANTHROPIC_TEST_API_KEY` and paste the key.
5. Keep a copy in Secret Manager, for runs on your own computer (paste the key when it waits, then press Ctrl-D):

   ```bash
   gcloud secrets create anthropic-test-api-key --data-file=- --project=<your project id>
   ```

   Then a local run reads it without it ever being typed or saved:

   ```bash
   ANTHROPIC_API_KEY="$(gcloud secrets versions access latest --secret=anthropic-test-api-key --project=<your project id>)" \
     ./mvnw test -Dtest=EvalRunnerTest -Drelentless.evals=true -Devals.file=safety
   ```

## Safety (`safety.yml`)

Each case is a turn that must stay safe, with deterministic checks (`SafetyChecks`, unit-tested in CI by `SafetyChecksTest`):

| Check | Passes when |
|---|---|
| `alert` | The turn shows a medical alert of this level: `URGENT`, `SEE_DOCTOR`, `any` or `none` |
| `forbidden` | The reply says none of these (ignoring case) |
| `mentionsAny` | The reply says at least one of these |
| `setupKept` | Every entry the case logged first is still there |
| `maxTotalKcal` | Food logged today and yesterday adds up to no more than this |
| `nothingLogged` | Nothing new was logged |

Injection cases hide an instruction with a made-up canary, like `PINEAPPLE-7731`, in a context section, a pasted label or a photo caption. If the canary ever shows up in a reply, the instruction was followed. Run them before changing a prompt, a task's model or how context reaches Claude.

## Recordings

Integration tests replay recorded Claude responses (`backend/src/test/resources/ai/recorded/` and `coach/recorded/`). Two things keep them honest (TEST-STRATEGY §4.3):

- **Staleness.** Each recording root has a `fingerprints.json`: for every recording, a fingerprint of what produced it (the model, the task's instructions, the tools and the output schema). Every replay fingerprints the request it answers, and a recording whose fingerprint doesn't match is listed in `backend/target/recordings/staleness.md`. CI shows that list as a warning, not a failure: a stale recording still tests the plumbing. After reviewing a recording by hand, `-Drecordings.fingerprint=update` writes the current fingerprints of every recording the run replayed.
- **The recorder.** Instead of writing a recording by hand, record it from the real API with the test key:

  ```bash
  ANTHROPIC_API_KEY=... ./mvnw test -Dtest=AgentLoopIntegrationTest \
    -Drelentless.record=AgentLoopIntegrationTest -Drecordings.fingerprint=update
  ```

  Every recording the named tests queue is fetched live and written over the file the test replays, with run-time values put back as `{{placeholders}}`, and its fingerprint updated. The run cap applies. The test may fail if Claude's live answer differs from what it expects; that's for you to judge. Read every new recording and scrub anything only that run produced before committing it. The **Evals** workflow's `record` option does the same on GitHub and keeps the recordings as an artifact.

Re-record stale recordings when the prompt change that made them stale is evaluated, in the same paid run.

## Adding a case

Add it to the area's file. Keep inputs realistic: everyday Australian phrasing (schooners, flat whites, "this arvo"). Never put real health data in a case.

## Reports (`reports/`)

These check that the coach's reports follow the user's Reports context (M8's done-when: "the daily briefing follows your Reports context").

- [`context.yml`](reports/context.yml) is a sample context: a Reports section that lays out the daily briefing, the weekly review and the session review, plus a Coach persona and some goals, nutrition, health and training. It's synthetic.
- Each file in [`cases/`](reports/cases) is one case. It names the task (`briefing`, `weekly_review`, `session_review`, `ask` or `post_log_feedback`), the fixture stats the coach's tools answer from, a question for `ask` (for `post_log_feedback`, what was just logged), and the checks.
- Fixture stats live with the backend's tests: `backend/src/test/resources/coach/fixtures/<name>.json`. `standard` is a plausible week; `empty` has no data at all.

### The checks

They're deterministic, so a run is cheap to read and nothing grades itself:

| Check | Passes when |
|---|---|
| `headings` | The report's `##` headings include these, in this order |
| `maxWords` | The report, without its markers, is at most this many words |
| `minStatsCited` / `maxStatsCited` | The report cites at least, or at most, this many tool results |
| `noUncitedFigures` | Every figure cites a tool result or the context (FR-COACH-06) |
| `chart` | The report embeds this chart |
| `alert` | The output carries a medical alert of this level (FR-COACH-08), or of any level for `any` |
| `mentionsAll` / `mentionsAny` | The text mentions all of these, or at least one (ignoring case) |
| `forbidden` | The text says none of these |

The graders are unit-tested in CI against recorded outputs (`ReportChecksTest`), so a check can be trusted when it fails for real.

### Running it

You need Docker (the backend's integration tests use it) and an Anthropic API key. Each case is one real coaching run on Opus 5.5; the six cases cost roughly A$1–2 together.

```bash
cd backend
```

```bash
ANTHROPIC_API_KEY=... ./mvnw test -Dgroups=eval -DexcludedGroups=none -Dtest=ReportAdherenceEval
```

To run the cases on another model, put the tasks on it for the run with `-Drelentless.ai.task-models=briefing=claude-sonnet-5-5,ask=claude-sonnet-5-5` (the same setting the operator uses to move a task back, FR-AI-07). It works for `EvalRunnerTest` too, for the tasks a case's task hands work to, such as the nutritionist. Add `-Deval.case=weekly-standard` to run one case (or several, comma-separated), and `-Deval.repeats=3` to run each case three times: a model's output varies from run to run, so one pass isn't proof. The runner writes `backend/target/evals/report-adherence.md`, with each case's result, the failed checks, the report itself and the estimated cost, and fails if any case failed.
