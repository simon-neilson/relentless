#!/usr/bin/env python3
"""Fails when line coverage in a gated area of the backend is under its minimum (SPEC NFR-MAINT-01).

Reads JaCoCo's CSV report, which `./mvnw verify` writes to backend/target/site/jacoco/jacoco.csv.
An area is a package and everything under it, counted together, so a small sub-package doesn't
fail the gate on its own. Prints a table, and appends it to the GitHub job summary when there is one.

  tool/coverage_gate.py [path/to/jacoco.csv]
"""
import csv
import os
import sys

MINIMUM = 0.80
AREAS = ["app.relentless.engine", "app.relentless.stats", "app.relentless.ai"]


def main() -> int:
    path = sys.argv[1] if len(sys.argv) > 1 else "backend/target/site/jacoco/jacoco.csv"
    if not os.path.exists(path):
        print(f"No coverage report at {path}. Run ./mvnw verify in backend/ first.", file=sys.stderr)
        return 2
    totals = {area: [0, 0] for area in AREAS}  # covered, missed
    with open(path, newline="") as f:
        for row in csv.DictReader(f):
            package = row["PACKAGE"]
            for area in AREAS:
                if package == area or package.startswith(area + "."):
                    totals[area][0] += int(row["LINE_COVERED"])
                    totals[area][1] += int(row["LINE_MISSED"])

    lines = ["| Area | Line coverage | Minimum |", "|---|---|---|"]
    failed = []
    for area, (covered, missed) in totals.items():
        total = covered + missed
        ratio = covered / total if total else 0.0
        mark = "" if ratio >= MINIMUM else " ❌"
        lines.append(f"| `{area}` | {ratio:.1%} ({covered}/{total}){mark} | {MINIMUM:.0%} |")
        if ratio < MINIMUM:
            failed.append(area)
    table = "\n".join(lines)
    print(table)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a") as f:
            f.write("### Backend coverage\n\n" + table + "\n")
    if failed:
        print(f"\nUnder {MINIMUM:.0%} line coverage: {', '.join(failed)}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
