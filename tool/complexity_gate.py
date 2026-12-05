#!/usr/bin/env python3
"""Fails when a function is more complex or longer than its budget (code reviews of 5 Dec 2026).

Runs lizard over the hand-written code of each part of the repo (leaving out generated code and
tests) and holds every function to two limits: cyclomatic complexity (CCN) of 15, and 100 lines
of code (lizard's NLOC, which leaves out blank and comment lines). A function over either limit
needs a line in its part's complexity_budget.txt, which holds the figures it had when it was
listed:

  - a function over a limit and not listed fails, so split it instead (into widgets or
    components, or smaller functions);
  - a listed function that has grown past either of its figures fails;
  - a listed function that is now within both limits, or is gone, only warns: take its line off
    when you're next in that file.

The lists may only shrink. Never add a line, or raise a figure, to get a change through.

  tool/complexity_gate.py [part ...]            check (from anywhere in the repo); the parts are
                                                mobile, backend and web, and none means all three
  tool/complexity_gate.py [part ...] --update   rewrite the lists from the code as it stands,
                                                keeping their headers; only for taking lines off
                                                (it refuses to add any, except when it writes a
                                                list for the first time)

Functions are named the way lizard names them, so two can share a name (Java overloads, or
anonymous functions in TypeScript). Those are matched by figures: the largest of a name against
the largest budget of that name, and so on.

Needs lizard (pipx install lizard==1.26.1, or pip). Prints a summary, and appends it to the GitHub
job summary when there is one.
"""
import csv
import io
import os
import shutil
import subprocess
import sys
from collections import defaultdict

CCN_LIMIT = 15
NLOC_LIMIT = 100


class Part:
    def __init__(self, name, label, sources, exclude):
        self.name = name  # its folder at the root of the repo
        self.label = label
        self.sources = sources  # under the folder
        self.exclude = exclude

    def header(self):
        return [
            f"# {self.label} functions over CCN {CCN_LIMIT} or {NLOC_LIMIT} lines, with the figures "
            "each had when listed (code",
            "# review of 5 Dec 2026). tool/complexity_gate.py fails a new one, or a listed one "
            "that grows. The",
            "# list may only shrink: split a function rather than add or raise a line. When a "
            "function comes",
            f"# within the limits, `tool/complexity_gate.py {self.name} --update` takes its line "
            "off.",
            "#",
            f"#   path (under {self.name}/)  function  CCN  lines",
        ]


PARTS = {
    "mobile": Part("mobile", "Phone", ["lib"],
                   ["*.g.dart", "*.freezed.dart", "*/api/generated/*", "*/l10n/*"]),
    "backend": Part("backend", "Backend", ["src/main/java"], []),
    # The API types (schema.d.ts) are generated; tests are left out.
    "web": Part("web", "Web", ["src"],
                ["*.d.ts", "*.test.ts", "*.test.tsx", "*/test/*"]),
}


def measure(folder, part):
    tool = shutil.which("lizard")
    command = ([tool] if tool else [sys.executable, "-m", "lizard"]) + part.sources + ["--csv"]
    for pattern in part.exclude:
        command += ["-x", pattern]
    out = subprocess.run(command, cwd=folder, capture_output=True, text=True)
    if out.returncode not in (0, 1):  # lizard exits 1 when it finds warnings
        sys.stderr.write(out.stderr)
        raise SystemExit("lizard failed; install it with: pipx install lizard==1.26.1")
    functions = []
    for row in csv.reader(io.StringIO(out.stdout)):
        # NLOC, CCN, tokens, parameters, length, location, file, name, long name, start, end
        functions.append((row[6], row[7], int(row[1]), int(row[0])))
    if not functions:
        raise SystemExit(f"lizard found no functions under {part.name}/")
    return functions


def read_budget(path):
    """The header, and each listed (path, name) with its figures, largest first."""
    header, budget = [], defaultdict(list)
    with open(path) as f:
        for raw in f:
            line = raw.split("#", 1)[0].strip()
            if not line:
                if not budget:
                    header.append(raw.rstrip("\n"))
                continue
            words = line.split()
            key = (words[0], " ".join(words[1:-2]))
            budget[key].append((int(words[-2]), int(words[-1])))
    for figures in budget.values():
        figures.sort(reverse=True)
    return header, budget


def over(ccn, nloc):
    return ccn > CCN_LIMIT or nloc > NLOC_LIMIT


def outliers_of(functions):
    found = defaultdict(list)
    for path, name, ccn, nloc in functions:
        if over(ccn, nloc):
            found[(path, name)].append((ccn, nloc))
    for figures in found.values():
        figures.sort(reverse=True)
    return found


def update(part, budget_path, header, budget, outliers):
    new = []
    for key, figures in sorted(outliers.items()):
        extra = len(figures) - len(budget.get(key, []))
        if extra > 0:
            new += [(key, f) for f in figures[-extra:]]
    if new:
        print(f"Refusing to add functions to {part.name}/complexity_budget.txt; split these "
              "instead:")
        for (path, name), (ccn, nloc) in new:
            print(f"  {path} {name} (CCN {ccn}, {nloc} lines)")
        return 1
    with open(budget_path, "w") as f:
        f.write("\n".join(header).rstrip("\n") + "\n\n")
        for key, figures in sorted(outliers.items()):
            for (ccn, nloc), (was_ccn, was_nloc) in zip(figures, budget[key]):
                f.write(f"{key[0]} {key[1]} {min(ccn, was_ccn)} {min(nloc, was_nloc)}\n")
    count = sum(len(f) for f in outliers.values())
    print(f"Wrote {count} functions to {part.name}/complexity_budget.txt.")
    return 0


def check(part, functions, budget, outliers):
    failures, done = [], []
    for key, figures in sorted(outliers.items()):
        allowed = budget.get(key, [])
        for i, (ccn, nloc) in enumerate(figures):
            if i >= len(allowed):
                failures.append(f"{key[0]} {key[1]}: CCN {ccn}, {nloc} lines (limits {CCN_LIMIT} "
                                f"and {NLOC_LIMIT}); split it")
            elif ccn > allowed[i][0] or nloc > allowed[i][1]:
                failures.append(f"{key[0]} {key[1]}: CCN {ccn}, {nloc} lines, budget CCN "
                                f"{allowed[i][0]}, {allowed[i][1]} lines; split it rather than "
                                "grow it")
    for key, allowed in sorted(budget.items()):
        for ccn, nloc in allowed[len(outliers.get(key, [])):]:
            done.append(f"{key[0]} {key[1]}")

    total = len(functions)
    ccn_over = sum(1 for _, _, ccn, _ in functions if ccn > CCN_LIMIT)
    ccn_30 = sum(1 for _, _, ccn, _ in functions if ccn > 30)
    long = sum(1 for _, _, _, nloc in functions if nloc > NLOC_LIMIT)
    mean = sum(ccn for _, _, ccn, _ in functions) / total
    listed = sum(len(f) for f in budget.values())
    summary = [
        f"### {part.label} complexity",
        "",
        f"{total} functions, mean CCN {mean:.2f}: {ccn_over} over CCN {CCN_LIMIT}, {ccn_30} over "
        f"CCN 30, {long} over {NLOC_LIMIT} lines. {listed} listed in "
        f"{part.name}/complexity_budget.txt.",
        "",
    ]
    if failures:
        summary += ["**Over budget:**", ""] + [f"- {line}" for line in failures] + [""]
    if done:
        summary += [f"Within the limits now, so their lines can come off ({len(done)}): "
                    f"run `tool/complexity_gate.py {part.name} --update`.", ""]
    text = "\n".join(summary)
    print(text)
    if done:
        print("\n".join(f"  {line}" for line in done))
        if os.environ.get("GITHUB_ACTIONS"):
            print(f"::warning title={part.label} complexity budget::{len(done)} listed functions "
                  f"are within the limits now. Run tool/complexity_gate.py {part.name} --update "
                  "to take their lines off.")
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as f:
            f.write(text + "\n")
    return 1 if failures else 0


def run(repo, part, updating):
    folder = os.path.join(repo, part.name)
    budget_path = os.path.join(folder, "complexity_budget.txt")
    functions = measure(folder, part)
    outliers = outliers_of(functions)
    if os.path.exists(budget_path):
        header, budget = read_budget(budget_path)
    elif updating:
        # The first list holds every function over a limit as it stood.
        header, budget = part.header(), outliers
    else:
        raise SystemExit(f"{part.name}/complexity_budget.txt is missing")
    if updating:
        return update(part, budget_path, header, budget, outliers)
    return check(part, functions, budget, outliers)


def main() -> int:
    args = sys.argv[1:]
    updating = "--update" in args
    names = [a for a in args if a != "--update"] or list(PARTS)
    unknown = [n for n in names if n not in PARTS]
    if unknown:
        raise SystemExit(f"Unknown part {', '.join(unknown)}: use {', '.join(PARTS)}")
    repo = subprocess.run(["git", "rev-parse", "--show-toplevel"], capture_output=True, text=True,
                          check=True).stdout.strip()
    results = [run(repo, PARTS[name], updating) for name in names]
    return 1 if any(results) else 0


if __name__ == "__main__":
    sys.exit(main())
