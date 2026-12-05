# System verification tests, tier 1

Load, stress, failure and soak tests on a GitHub runner (TEST-STRATEGY §5.5). They run the API image with the `e2e` and `svt` profiles, capped at one CPU and 1 GiB as on Cloud Run, against a throwaway Postgres. Claude is simulated and sign-in is made up, so a run costs nothing. **Never point them at prod**: the `e2e` profile they need refuses to start alongside `prod`.

| Test | What it does | Passes when |
|---|---|---|
| `load` | 50 synthetic users live a compressed day each for 15 minutes | Non-AI p95 under 300 ms, the coach's first words within 800 ms (300 of them simulated), no 5xx, every logged entry saved exactly once |
| `stress` | Ramps up to 400 users until p95 passes 1 s or errors start | Records the ceiling; no lost or doubled writes |
| `failure` | The load test, with Postgres restarted after 4 minutes and 10% of Claude's calls failing | The API recovers without a restart; no lost or doubled writes |
| `soak` | The load test for 2 hours | As load, plus heap after GC and container memory up no more than 10% over the last hour, and the last 10 minutes' p95 within 20% of the first's |

A user's day: open the app (stats, the day, goals, tiles), about 8 food logs (most typed to the coach, the rest tapped in), a Health Connect sync after every second log, a training session of 25 sets, the day's briefing and a question. A fifth of writes are sent twice with the same idempotency key, as a retry after a lost answer would be.

The synthetic users are seeded (`SEED`), each with 60 days of made-up weights, meals, walks and device totals and a context section of their own, so runs compare like with like.

## Running

**On GitHub:** Actions > SVT > Run workflow, and choose the test. It runs every test each Sunday, and the load test on a pull request labelled `svt`. Each run's table is in the job summary, and its results and samples are kept as an artifact for 90 days.

**Locally**, against the API jar with the local database (backend README), and [k6](https://grafana.com/docs/k6/latest/set-up/install-k6/):

```bash
java -jar backend/target/relentless-api.jar --spring.profiles.active=e2e,svt
```

```bash
k6 run -e TEST=load -e USERS=5 -e DURATION=2m svt/k6/day.js
```

`USERS`, `DURATION`, `HISTORY_DAYS`, `PAUSE` (seconds between a user's actions), `MAX_VUS` (stress) and `SEED` change the run. The `svt` profile serves metrics on port 8081 only; `svt/sample.sh` records them and `svt/check.py` judges a run.

## Files

- `compose.yml`: the stack, with the API's limits.
- `k6/lib.js`: signing in, the synthetic users and their history.
- `k6/day.js`: the day, the four tests and their thresholds, and the exactly-once count.
- `sample.sh`, `check.py`: memory and pool samples, and the checks that need the whole run.

## Tier 2: staging

`.github/workflows/staging.yml` runs `k6/day.js` against the private staging service on Cloud Run with `TIER=2` (only errors and duplicates pass or fail it, because the runner is far from Sydney) and `GATE_TOKEN`, an identity token sent as `X-Serverless-Authorization` so the app's own `Authorization` header is untouched. `cloudrun.py` then reads what Cloud Run measured: latency p50, p95 and p99, the most instances at once and answers by status code, and waits for the service to scale to zero for the cold start test. Setting staging up: infra/README.md, "Staging".

