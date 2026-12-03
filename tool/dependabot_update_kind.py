#!/usr/bin/env python3
"""Says whether a Dependabot pull request may merge itself (.github/workflows/dependabot-merge.yml).

Reads the pull request's commit messages on stdin. Dependabot ends each with an
`updated-dependencies` block that gives every dependency's `update-type`. The answer is
"merge" only when there is at least one, and all are minor or patch updates. Anything else,
a major update or a message without the block, waits for a person or a thread. Prints the
answer on the first line, then one line per dependency.
"""

import re
import sys

ALLOWED = {"version-update:semver-minor", "version-update:semver-patch"}


def decide(messages):
    names = re.findall(r"^-?\s*dependency-name:\s*(\S+)", messages, re.MULTILINE)
    kinds = re.findall(r"^\s*update-type:\s*(\S+)", messages, re.MULTILINE)
    if not kinds:
        return "wait", ["No updated-dependencies block, so the update type is unknown."]
    details = [f"{name}: {kind}" for name, kind in zip(names, kinds)] or kinds
    return ("merge" if all(kind in ALLOWED for kind in kinds) else "wait"), details


if __name__ == "__main__":
    answer, details = decide(sys.stdin.read())
    print(answer)
    print("\n".join(details))
