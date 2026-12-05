#!/usr/bin/env python3
"""Fails when a phone function is more complex or longer than its budget (code review of 5 Dec 2026).

Runs lizard over the app's hand-written code (mobile/lib, leaving out generated code) and holds
every function to two limits: cyclomatic complexity (CCN) of 15, and 100 lines of code (lizard's
NLOC, which leaves out blank and comment lines). A function over either limit needs a line in
mobile/complexity_budget.txt, which holds the figures it had when it was listed:

  - a function over a limit and not listed fails, so split it instead (into widgets, or smaller
    functions);
  - a listed function that has grown past either of its figures fails;
  - a listed function that is now within both limits, or is gone, is only reported: take its line
    off when you're next in that file.

The list may only shrink. Never add a line, or raise a figure, to get a change through.

  tool/complexity_gate.py            check (from anywhere in the repo)
  tool/complexity_gate.py --update   rewrite the list from the code as it stands, keeping its
                                     header; only for taking lines off (it refuses to add any,
                                     except when it writes the list for the first time)

Needs lizard (pipx install lizard==1.26.1, or pip). Prints a summary, and appends it to the GitHub job
summary when there is one.
"""
import csv
import io
import os
import shutil
import subprocess
import sys

CCN_LIMIT = 15
NLOC_LIMIT = 100
EXCLUDE = ["*.g.dart", "*.freezed.dart", "*/api/generated/*", "*/l10n/*"]


HEADER = [
    "# Phone functions over CCN 15 or 100 lines, with the figures each had when listed (code review",
    "# of 5 Dec 2026). tool/complexity_gate.py fails a new one, or a listed one that grows. The list",
    "# may only shrink: split a function rather than add or raise a line. When a function comes",
    "# within the limits, `tool/complexity_gate.py --update` takes its line off.",
    "#",
    "#   path (under mobile/)  function  CCN  lines",
]


def measure(mobile):
    tool = shutil.which("lizard")
    command = ([tool] if tool else [sys.executable, "-m", "lizard"]) + ["lib", "--csv"]
    for pattern in EXCLUDE:
        command += ["-x", pattern]
    out = subprocess.run(command, cwd=mobile, capture_output=True, text=True)
    if out.returncode not in (0, 1):  # lizard exits 1 when it finds warnings
        sys.stderr.write(out.stderr)
        raise SystemExit("lizard failed; install it with: pipx install lizard==1.26.1")
    functions = []
    for row in csv.reader(io.StringIO(out.stdout)):
        # NLOC, CCN, tokens, parameters, length, location, file, name, long name, start, end
        functions.append((row[6], row[7], int(row[1]), int(row[0])))
    if not functions:
        raise SystemExit("lizard found no functions under mobile/lib")
    return functions


def read_budget(path):
    header, budget = [], {}
    with open(path) as f:
        for raw in f:
            line = raw.split("#", 1)[0].strip()
            if not line:
                if not budget:
                    header.append(raw.rstrip("\n"))
                continue
            path_, name, ccn, nloc = line.split()
            budget[(path_, name)] = (int(ccn), int(nloc))
    return header, budget


def over(ccn, nloc):
    return ccn > CCN_LIMIT or nloc > NLOC_LIMIT


def main() -> int:
    repo = subprocess.run(["git", "rev-parse", "--show-toplevel"], capture_output=True, text=True,
                          check=True).stdout.strip()
    mobile = os.path.join(repo, "mobile")
    budget_path = os.path.join(mobile, "complexity_budget.txt")
    functions = measure(mobile)
    if os.path.exists(budget_path):
        header, budget = read_budget(budget_path)
    elif "--update" in sys.argv[1:]:
        # The first list holds every function over a limit as it stood.
        header = HEADER
        budget = {(p, n): (c, l) for p, n, c, l in functions if over(c, l)}
    else:
        raise SystemExit("mobile/complexity_budget.txt is missing")
    outliers = {(path, name): (ccn, nloc) for path, name, ccn, nloc in functions if over(ccn, nloc)}

    if "--update" in sys.argv[1:]:
        new = sorted(set(outliers) - set(budget))
        if new:
            print("Refusing to add functions to the budget; split these instead:")
            for key in new:
                print(f"  {key[0]} {key[1]} (CCN {outliers[key][0]}, {outliers[key][1]} lines)")
            return 1
        with open(budget_path, "w") as f:
            f.write("\n".join(header).rstrip("\n") + "\n\n")
            for (path, name), (ccn, nloc) in sorted(outliers.items()):
                f.write(f"{path} {name} {min(ccn, budget[(path, name)][0])} "
                        f"{min(nloc, budget[(path, name)][1])}\n")
        print(f"Wrote {len(outliers)} functions to mobile/complexity_budget.txt.")
        return 0

    failures, done = [], []
    for key, (ccn, nloc) in sorted(outliers.items()):
        allowed = budget.get(key)
        if allowed is None:
            failures.append(f"{key[0]} {key[1]}: CCN {ccn}, {nloc} lines (limits {CCN_LIMIT} and "
                            f"{NLOC_LIMIT}); split it")
        elif ccn > allowed[0] or nloc > allowed[1]:
            failures.append(f"{key[0]} {key[1]}: CCN {ccn}, {nloc} lines, budget CCN {allowed[0]}, "
                            f"{allowed[1]} lines; split it rather than grow it")
    for key in sorted(set(budget) - set(outliers)):
        done.append(f"{key[0]} {key[1]}")

    total = len(functions)
    ccn_over = sum(1 for _, _, ccn, _ in functions if ccn > CCN_LIMIT)
    ccn_30 = sum(1 for _, _, ccn, _ in functions if ccn > 30)
    long = sum(1 for _, _, _, nloc in functions if nloc > NLOC_LIMIT)
    mean = sum(ccn for _, _, ccn, _ in functions) / total
    summary = [
        "### Phone complexity",
        "",
        f"{total} functions, mean CCN {mean:.2f}: {ccn_over} over CCN {CCN_LIMIT}, {ccn_30} over "
        f"CCN 30, {long} over {NLOC_LIMIT} lines. {len(budget)} listed in "
        "mobile/complexity_budget.txt.",
        "",
    ]
    if failures:
        summary += ["**Over budget:**", ""] + [f"- {line}" for line in failures] + [""]
    if done:
        summary += [f"Within the limits now, so their lines can come off ({len(done)}): "
                    "run `tool/complexity_gate.py --update`.", ""]
    text = "\n".join(summary)
    print(text)
    if done:
        print("\n".join(f"  {line}" for line in done))
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as f:
            f.write(text + "\n")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
