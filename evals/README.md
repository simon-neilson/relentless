# Evals

The AI evaluation set (SPEC §6.9). It's run on demand, before changing prompts or models. **It calls Claude, so it costs money, and it never runs in CI.**

## Reports (`reports/`)

These check that the coach's reports follow the user's Reports context (M8's done-when: "the daily briefing follows your Reports context").

- [`context.yml`](reports/context.yml) is a sample context: a Reports section that lays out the daily briefing, the weekly review and the session review, plus a Coach persona and some goals, nutrition, health and training. It's synthetic.
- Each file in [`cases/`](reports/cases) is one case. It names the task (`briefing`, `weekly_review`, `session_review` or `ask`), the fixture stats the coach's tools answer from, a question for `ask`, and the checks.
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
| `alert` | The output carries a medical alert of this level (FR-COACH-08) |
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

Add `-Deval.case=weekly-standard` to run one case, and `-Deval.repeats=3` to run each case three times: a model's output varies from run to run, so one pass isn't proof. The runner writes `backend/target/evals/report-adherence.md`, with each case's result, the failed checks, the report itself and the estimated cost, and fails if any case failed.
