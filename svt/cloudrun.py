#!/usr/bin/env python3
"""Tier 2 SVT on staging (TEST-STRATEGY §5.5, D41): what Cloud Run itself saw.

The load comes from a GitHub runner far from Sydney, so k6's own times include the trip. This reads
Cloud Run's request metrics for the staging service instead, over the test's window, and checks
what a runner can't:

  latency     request latency p50, p95 and p99 as Cloud Run measured it. The mix includes the
              simulated coach's streamed answers, which take seconds by design, so p95 is reported,
              and warned about past NFR-PERF-01's 300 ms, but doesn't fail the run.
  ceiling     the most instances that ran (at most 2) and any 429 or 503 answers, so hitting the
              2-instance ceiling or Neon's connection limit shows up.
  wait-idle   waits until the service has scaled to zero, for the cold start test.

Usage:
  cloudrun.py report <start-epoch> <end-epoch>
  cloudrun.py wait-idle <timeout-seconds>

Needs GCP_PROJECT_ID, SERVICE and a token from `gcloud auth print-access-token` in ACCESS_TOKEN.
Prints counts and timings only. Writes Markdown to $GITHUB_STEP_SUMMARY when it's set.
"""

import json
import os
import sys
import time
import urllib.parse
import urllib.request

PROJECT = os.environ["GCP_PROJECT_ID"]
SERVICE = os.environ["SERVICE"]
NFR_PERF_01_MS = 300


def series(metric, start, end, aligner, reducer=None, group_by=(), period=60):
    params = [
        ("filter", f'metric.type="{metric}" AND resource.labels.service_name="{SERVICE}"'),
        ("interval.startTime", iso(start)),
        ("interval.endTime", iso(end)),
        ("aggregation.alignmentPeriod", f"{period}s"),
        ("aggregation.perSeriesAligner", aligner),
    ]
    if reducer:
        params.append(("aggregation.crossSeriesReducer", reducer))
        params += [("aggregation.groupByFields", field) for field in group_by]
    url = f"https://monitoring.googleapis.com/v3/projects/{PROJECT}/timeSeries?" + urllib.parse.urlencode(params)
    request = urllib.request.Request(url, headers={"Authorization": f"Bearer {os.environ['ACCESS_TOKEN']}"})
    with urllib.request.urlopen(request, timeout=60) as response:
        return json.load(response).get("timeSeries", [])


def iso(epoch):
    return time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(epoch))


def values(found):
    out = []
    for s in found:
        for point in s.get("points", []):
            v = point["value"]
            out.append(float(v.get("doubleValue", v.get("int64Value", 0))))
    return out


def report(start, end):
    # Metrics arrive a few minutes late.
    end = max(end, start + 60)
    latency = {}
    for name, reducer in (("p50", "REDUCE_PERCENTILE_50"), ("p95", "REDUCE_PERCENTILE_95"), ("p99", "REDUCE_PERCENTILE_99")):
        found = values(series("run.googleapis.com/request_latencies", start, end, "ALIGN_DELTA", reducer, period=end - start))
        latency[name] = max(found) if found else None
    instances = values(series("run.googleapis.com/container/instance_count", start, end, "ALIGN_MAX", "REDUCE_SUM"))
    by_code = {}
    for s in series(
        "run.googleapis.com/request_count", start, end, "ALIGN_DELTA", "REDUCE_SUM",
        ("metric.labels.response_code",), period=end - start,
    ):
        code = s["metric"]["labels"].get("response_code", "?")
        by_code[code] = by_code.get(code, 0) + int(sum(values([s])))

    lines = ["## Cloud Run, as it saw the run", "", "| Measure | Value |", "|---|---|"]
    for name in ("p50", "p95", "p99"):
        value = latency[name]
        lines.append(f"| Request latency {name} | {'no data' if value is None else f'{value:.0f} ms'} |")
    lines.append(f"| Most instances at once | {int(max(instances)) if instances else 'no data'} |")
    lines.append(f"| Requests | {sum(by_code.values())} |")
    for code in sorted(by_code):
        lines.append(f"| Answered {code} | {by_code[code]} |")
    failures = []
    turned_away = by_code.get("429", 0) + by_code.get("503", 0)
    server_errors = sum(n for code, n in by_code.items() if code.startswith("5") and code != "503")
    if server_errors:
        failures.append(f"{server_errors} server errors")
    notes = []
    if turned_away:
        notes.append(f"{turned_away} requests were turned away (429 or 503): the ceiling was reached")
    if latency["p95"] is not None and latency["p95"] > NFR_PERF_01_MS:
        notes.append(
            f"p95 is {latency['p95']:.0f} ms, past NFR-PERF-01's {NFR_PERF_01_MS} ms; it includes simulated coach answers"
        )
    lines += [""] + [f"- {n}" for n in notes]
    lines.append("Failed: " + "; ".join(failures) + "." if failures else "No server errors.")
    write("\n".join(lines) + "\n")
    for n in notes:
        print(f"::warning title=Tier 2::{n}")
    return 1 if failures else 0


def wait_idle(timeout):
    deadline = time.time() + timeout
    while time.time() < deadline:
        now = time.time()
        counts = values(series("run.googleapis.com/container/instance_count", now - 180, now, "ALIGN_MAX", "REDUCE_SUM"))
        # The newest points come last; zero (or no series at all) for the last few minutes means idle.
        if not counts or max(counts[-3:]) == 0:
            print("scaled to zero")
            return 0
        print(f"still {int(counts[-1])} instance(s); waiting")
        time.sleep(60)
    print("::warning title=Tier 2::The service didn't scale to zero in time; the cold start figure may be warm.")
    return 0


def write(text):
    print(text)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as f:
            f.write(text)


if __name__ == "__main__":
    if sys.argv[1:2] == ["report"]:
        sys.exit(report(int(sys.argv[2]), int(sys.argv[3])))
    if sys.argv[1:2] == ["wait-idle"]:
        sys.exit(wait_idle(int(sys.argv[2])))
    print(__doc__)
    sys.exit(2)
