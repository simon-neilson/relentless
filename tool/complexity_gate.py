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

A part can also hold a bar for its grade (the phone holds the A bar of the phone complexity plan):
no function over CCN 30, at most 37 over CCN 15 and 5 over 100 lines, at most 5 files over 800
lines, and a mean CCN that may not rise. Lower the bar's figures as the code improves; never raise
them.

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
import fnmatch
import io
import os
import shutil
import subprocess
import sys
from collections import defaultdict

CCN_LIMIT = 15
NLOC_LIMIT = 100
FILE_LINES = 800


class Bar:
    """Ceilings for a whole part, on top of the per-function budget (the phone's A bar, 5 Dec
    2026). The budget already stops each figure rising; these keep the part at its grade even if
    someone raises a line in the budget."""

    def __init__(self, grade, max_ccn, over_ccn, over_lines, long_files, mean):
        self.grade = grade
        self.max_ccn = max_ccn  # no function, listed or not, above this
        self.over_ccn = over_ccn  # at most this many functions over CCN_LIMIT
        self.over_lines = over_lines  # at most this many over NLOC_LIMIT
        self.long_files = long_files  # at most this many files over FILE_LINES
        self.mean = mean  # mean CCN may not rise above this

    def failures(self, functions, files):
        ccns = [ccn for _, _, ccn, _ in functions]
        mean = sum(ccns) / len(ccns)
        long_files = [path for path, lines in files if lines > FILE_LINES]
        checks = [
            (max(ccns) <= self.max_ccn, f"a function is over CCN {self.max_ccn}"),
            (sum(c > CCN_LIMIT for c in ccns) <= self.over_ccn,
             f"more than {self.over_ccn} functions over CCN {CCN_LIMIT}"),
            (sum(n > NLOC_LIMIT for *_, n in functions) <= self.over_lines,
             f"more than {self.over_lines} functions over {NLOC_LIMIT} lines"),
            (len(long_files) <= self.long_files,
             f"more than {self.long_files} files over {FILE_LINES} lines "
             f"({', '.join(sorted(long_files))}); split one"),
            (round(mean, 2) <= self.mean, f"mean CCN {mean:.2f} is above {self.mean}"),
        ]
        return [f"{self.grade} bar: {text}" for ok, text in checks if not ok]


class Part:
    def __init__(self, name, label, sources, exclude, bar=None):
        self.name = name  # its folder at the root of the repo
        self.label = label
        self.sources = sources  # under the folder
        self.exclude = exclude
        self.bar = bar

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
                   ["*.g.dart", "*.freezed.dart", "*/api/generated/*", "*/l10n/*"],
                   # The A bar from the phone complexity plan. The mean is held where it stands
                   # (the plan's target is 3.8): lower it as it falls, never raise it.
                   Bar("A", max_ccn=30, over_ccn=37, over_lines=5, long_files=5, mean=3.96)),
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


def file_lengths(folder, part):
    """Each hand-written source file under the part, with its line count."""
    found = []
    for source in part.sources:
        for root, _, names in os.walk(os.path.join(folder, source)):
            for name in names:
                path = os.path.relpath(os.path.join(root, name), folder)
                if any(fnmatch.fnmatch(path, p) or fnmatch.fnmatch(name, p) for p in part.exclude):
                    continue
                if os.path.splitext(name)[1] in (".dart", ".java", ".ts", ".tsx"):
                    with open(os.path.join(folder, path), encoding="utf-8") as f:
                        found.append((path, sum(1 for _ in f)))
    return found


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


def check(part, functions, budget, outliers, files):
    failures, done = [], []
    if part.bar:
        failures += part.bar.failures(functions, files)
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
    return check(part, functions, budget, outliers, file_lengths(folder, part))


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
