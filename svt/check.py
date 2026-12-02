#!/usr/bin/env python3
"""Checks a Tier 1 SVT run against TEST-STRATEGY §5.5 and writes the result to the job summary.

k6's own thresholds cover response times, server errors and duplicates. This adds what needs the
whole run: no lost writes, a flat memory line and a steady p95 over a soak, and a pool that never ran
dry. Usage: check.py <test> <svt-result.json> <samples.jsonl> [k6.csv.gz]
"""

import csv
import gzip
import json
import os
import re
import statistics
import sys


def mebibytes(text):
    match = re.match(r"([\d.]+)\s*([KMG]i?B)", text or "")
    if not match:
        return None
    scale = {"KiB": 1 / 1024, "KB": 1 / 1024, "MiB": 1, "MB": 1, "GiB": 1024, "GB": 1024}
    return float(match.group(1)) * scale[match.group(2)]


def growth(points, window):
    """How much the median of the last `window` seconds grew over the median of the window an hour
    before it ended (or the run's first window, for a shorter run)."""
    if len(points) < 4:
        return None
    end = points[-1][0]
    start = max(points[0][0], end - 3600)
    first = [v for t, v in points if start <= t < start + window]
    last = [v for t, v in points if t >= end - window]
    if not first or not last:
        return None
    return statistics.median(last) / statistics.median(first) - 1


def p95(values):
    return statistics.quantiles(values, n=20)[-1] if len(values) >= 20 else None


def main():
    test, result_path, samples_path = sys.argv[1:4]
    csv_path = sys.argv[4] if len(sys.argv) > 4 else None
    result = json.load(open(result_path))
    samples = [json.loads(line) for line in open(samples_path) if line.strip()] if os.path.exists(samples_path) else []

    rows, failures = [], []

    def row(what, value, passed=None):
        mark = "" if passed is None else (" ✅" if passed else " ❌")
        rows.append(f"| {what} | {value}{mark} |")
        if passed is False:
            failures.append(what)

    fmt = lambda v, unit="": "–" if v is None else f"{v:.0f}{unit}"
    row("Users", result["users"])
    row("Requests", fmt(result["requests"]))
    row("Most users at once", fmt(result["maxVus"]))
    row("Non-AI p95", fmt(result["apiP95Ms"], " ms"), None if test == "stress" else (result["apiP95Ms"] or 0) < 300)
    row("Coach's first words p95", fmt(result["coachFirstByteP95Ms"], " ms"))
    row("Server errors", fmt(result["serverErrors"]), None if test in ("stress", "failure") else result["serverErrors"] == 0)
    lost = result["entriesLogged"] - result["entriesFound"]
    row("Entries logged / found", f"{result['entriesLogged']:.0f} / {result['entriesFound']:.0f}", lost == 0)
    row("Duplicates", fmt(result["duplicateEntries"]), result["duplicateEntries"] == 0)

    timeouts = [s["poolTimeouts"] for s in samples if s.get("poolTimeouts") is not None]
    if timeouts:
        row("Connection pool timeouts", fmt(max(timeouts)), max(timeouts) == 0 if test != "stress" else None)
    pending = [s["poolPending"] for s in samples if s.get("poolPending") is not None]
    if pending:
        row("Most requests waiting for a connection", fmt(max(pending)))

    live = [(s["at"], s["liveDataBytes"]) for s in samples if s.get("liveDataBytes")]
    container = [(s["at"], mebibytes(s.get("container"))) for s in samples if mebibytes(s.get("container"))]
    if container:
        row("Container memory, last", fmt(container[-1][1], " MiB"))
    if test == "soak":
        heap = growth(live, 600)
        row("Heap after GC, growth over the last hour", "–" if heap is None else f"{heap:+.0%}", heap is not None and heap <= 0.10)
        mem = growth(container, 600)
        row("Container memory, growth over the last hour", "–" if mem is None else f"{mem:+.0%}", mem is not None and mem <= 0.10)
        if csv_path and os.path.exists(csv_path):
            times = []
            with gzip.open(csv_path, "rt") as f:
                for r in csv.DictReader(f):
                    if r["metric_name"] == "api_ms":
                        times.append((int(r["timestamp"]), float(r["metric_value"])))
            if times:
                start, end = times[0][0], times[-1][0]
                first = p95([v for t, v in times if t < start + 600])
                last = p95([v for t, v in times if t >= end - 600])
                drift = None if not first or not last else last / first - 1
                row("p95, last 10 minutes against the first", "–" if drift is None else f"{fmt(first)} → {fmt(last)} ms ({drift:+.0%})",
                    drift is not None and drift <= 0.20)

    summary = "\n".join([f"### SVT tier 1: {test}", "", "| | |", "|---|---|", *rows, ""])
    print(summary)
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as out:
            out.write(summary + "\n")
    if failures:
        print("Failed: " + ", ".join(failures), file=sys.stderr)
        sys.exit(1)


if __name__ == "__main__":
    main()
