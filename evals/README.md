# Evaluations

The evaluation set for Relentless's AI tasks (SPEC §6.9, FR-AI-06). Run it before changing a prompt or a task's model, to compare quality, latency and cost on the same cases.

**It calls Claude and costs money, so it never runs in CI.** A full run of the cases here, on one model, costs a few cents.

## What's here

`cases/*.yml` hold the cases, one file per area:

- `logging.yml`: typed input for the `assistant` task, with reference ranges for the entries it should log (energy, protein, alcohol) and the measurements it must log exactly.
- `backfill.yml`: periods described from memory, for the `backfill` task, with the days the draft must cover and a range for each day's energy.

Each case has:
- an `id` and a `task`
- the `input` the person types
- optional scripted `answers` to the coach's questions, used in order
- optional `setup` entries logged first
- `expect`: what must come out

Reference ranges are deliberately wide. They check that an estimate is sensible, not that it matches one number.

## Run it

You need Docker running (it uses the same Postgres as the integration tests) and an API key. From `backend/`:

```bash
ANTHROPIC_API_KEY=... ./mvnw test -Dtest=EvalRunnerTest -Drelentless.evals=true
```

To compare models, list them. Each case runs once per model, on that task:

```bash
ANTHROPIC_API_KEY=... ./mvnw test -Dtest=EvalRunnerTest -Drelentless.evals=true -Devals.models=claude-haiku-5-5,claude-sonnet-5-5
```

The runner prints a table with each case's result, latency and estimated A$ cost from the usage ledger. It also writes the table to `evals/results/` (not committed).

## Adding a case

Add it to the area's file. Keep inputs realistic: everyday Australian phrasing (schooners, flat whites, "this arvo"). Never put real health data in a case.
