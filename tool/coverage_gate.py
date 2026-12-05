#!/usr/bin/env python3
"""Fails when a backend package's coverage is under its floor (SPEC NFR-MAINT-01).

Reads JaCoCo's CSV report, which `./mvnw verify` writes to backend/target/site/jacoco/jacoco.csv,
and the floors in tool/coverage_floors.txt. Every feature package is held to a floor: an area is a
package and everything under it, counted together, so a small sub-package doesn't fail the gate on
its own. Each area has a line floor, and some a branch floor too. A package with no line in the
floors file is held to the default line floor.

The floors sit just under where each package stood when they were set, so coverage can only go up
(code review of 5 Dec 2026). Raise them as tests are added; never lower one to get a change through.

Prints a table, and appends it to the GitHub job summary when there is one.

  tool/coverage_gate.py [path/to/jacoco.csv] [path/to/coverage_floors.txt]
"""
import csv
import os
import sys

PREFIX = "app.relentless."
DEFAULT_LINES = 0.80


def read_floors(path):
    floors = {}
    with open(path) as f:
        for raw in f:
            line = raw.split("#", 1)[0].strip()
            if not line:
                continue
            parts = line.split()
            lines = float(parts[1]) / 100
            branches = float(parts[2]) / 100 if len(parts) > 2 and parts[2] != "-" else None
            floors[parts[0]] = (lines, branches)
    return floors


def main() -> int:
    here = os.path.dirname(os.path.abspath(__file__))
    path = sys.argv[1] if len(sys.argv) > 1 else "backend/target/site/jacoco/jacoco.csv"
    floors_path = sys.argv[2] if len(sys.argv) > 2 else os.path.join(here, "coverage_floors.txt")
    if not os.path.exists(path):
        print(f"No coverage report at {path}. Run ./mvnw verify in backend/ first.", file=sys.stderr)
        return 2
    floors = read_floors(floors_path)

    # covered and missed lines, covered and missed branches, by area
    totals = {}
    with open(path, newline="") as f:
        for row in csv.DictReader(f):
            package = row["PACKAGE"]
            if not package.startswith(PREFIX):
                continue
            area = package[len(PREFIX):].split(".", 1)[0]
            t = totals.setdefault(area, [0, 0, 0, 0])
            t[0] += int(row["LINE_COVERED"])
            t[1] += int(row["LINE_MISSED"])
            t[2] += int(row["BRANCH_COVERED"])
            t[3] += int(row["BRANCH_MISSED"])

    lines = ["| Area | Lines | Floor | Branches | Floor |", "|---|---|---|---|---|"]
    failed = []
    for area in sorted(totals):
        lc, lm, bc, bm = totals[area]
        line_ratio = lc / (lc + lm) if lc + lm else 1.0
        branch_ratio = bc / (bc + bm) if bc + bm else 1.0
        line_floor, branch_floor = floors.get(area, (DEFAULT_LINES, None))
        line_ok = line_ratio >= line_floor
        branch_ok = branch_floor is None or branch_ratio >= branch_floor
        lines.append(
            f"| `{area}` | {line_ratio:.1%}{'' if line_ok else ' ❌'} | {line_floor:.0%} "
            f"| {branch_ratio:.1%}{'' if branch_ok else ' ❌'} "
            f"| {'' if branch_floor is None else f'{branch_floor:.0%}'} |"
        )
        if not line_ok:
            failed.append(f"{area} lines {line_ratio:.1%} < {line_floor:.0%}")
        if not branch_ok:
            failed.append(f"{area} branches {branch_ratio:.1%} < {branch_floor:.0%}")
    lc = sum(t[0] for t in totals.values())
    lm = sum(t[1] for t in totals.values())
    bc = sum(t[2] for t in totals.values())
    bm = sum(t[3] for t in totals.values())
    lines.append(f"| **all** | {lc / max(lc + lm, 1):.1%} | | {bc / max(bc + bm, 1):.1%} | |")
    table = "\n".join(lines)
    print(table)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a") as f:
            f.write("### Backend coverage\n\n" + table + "\n")
    if failed:
        print("\nUnder the floor:\n  " + "\n  ".join(failed), file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
