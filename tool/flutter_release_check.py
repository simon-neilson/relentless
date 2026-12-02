#!/usr/bin/env python3
"""Says whether a newer stable Flutter is out than the one CI pins, and whether it fixes a
security issue (.github/workflows/flutter-release.yml).

Dependabot can't see the Flutter and Dart SDKs, so this watches them instead. It reads the pinned
version from the workflows, Flutter's release list, the Flutter and Dart changelogs, and the
security advisories that the workflow saves for the Flutter and Dart repos. It prints a JSON
report: {pinned, latest, dart, newer, security, title, body}. `newer` is empty when CI is up to
date. A release counts as a security release when an advisory was published after the pinned
release, or the new versions' changelog entries mention a security fix or a CVE.

Usage: flutter_release_check.py [advisories.json ...]
"""

import json
import re
import sys
import urllib.request
from pathlib import Path

RELEASES = "https://storage.googleapis.com/flutter_infra_release/releases/releases_linux.json"
FLUTTER_CHANGELOG = "https://raw.githubusercontent.com/flutter/flutter/stable/CHANGELOG.md"
DART_CHANGELOG = "https://raw.githubusercontent.com/dart-lang/sdk/main/CHANGELOG.md"
WORKFLOWS = Path(__file__).resolve().parent.parent / ".github" / "workflows"
SECURITY = re.compile(r"\bsecurity\b|\bCVE-\d{4}-\d+|\bvulnerab", re.IGNORECASE)


def version_key(version):
    return tuple(int(part) for part in re.findall(r"\d+", version)[:3])


def pinned_versions(workflows=WORKFLOWS):
    """Every flutter-version the workflows pin, by file."""
    found = {}
    for path in sorted(workflows.glob("*.yml")):
        for match in re.finditer(r'flutter-version:\s*"?([\d.]+)"?', path.read_text()):
            found.setdefault(match.group(1), []).append(path.name)
    return found


def fetch(url):
    with urllib.request.urlopen(url, timeout=30) as response:
        return response.read().decode()


def stable_releases(feed):
    """Stable releases, newest first, one per version."""
    seen, releases = set(), []
    for release in feed["releases"]:
        if release["channel"] == "stable" and release["version"] not in seen:
            seen.add(release["version"])
            releases.append(release)
    return sorted(releases, key=lambda r: version_key(r["version"]), reverse=True)


def changelog_sections(changelog, versions):
    """The changelog text under each heading that names one of the versions."""
    sections, current = {}, None
    for line in changelog.splitlines():
        if line.startswith("#"):
            heading = re.match(r"^#{1,3}\s+\[?v?(\d+\.\d+\.\d+)", line)
            current = heading.group(1) if heading and heading.group(1) in versions else None
            continue
        if current:
            sections.setdefault(current, []).append(line)
    return {version: "\n".join(lines) for version, lines in sections.items()}


def security_reasons(newer, pinned_release, flutter_log, dart_log, advisories):
    reasons = []
    flutter_versions = {r["version"] for r in newer}
    dart_versions = {r["dart_sdk_version"] for r in newer} - {pinned_release["dart_sdk_version"]}
    for name, log, versions in (
        ("Flutter", flutter_log, flutter_versions),
        ("Dart", dart_log, dart_versions),
    ):
        for version, text in changelog_sections(log, versions).items():
            if SECURITY.search(text):
                reasons.append(f"The {name} {version} changelog mentions a security fix.")
    since = pinned_release["release_date"]
    for advisory in advisories:
        published = advisory.get("published_at") or ""
        if published > since:
            ident = advisory.get("cve_id") or advisory.get("ghsa_id") or "An advisory"
            summary = advisory.get("summary", "").strip()
            severity = advisory.get("severity") or "unknown"
            reasons.append(f"{ident} ({severity}): {summary} {advisory.get('html_url', '')}".strip())
    return reasons


def report(feed, pins, flutter_log, dart_log, advisories):
    if len(pins) != 1:
        raise SystemExit(f"The workflows pin different Flutter versions: {pins}")
    pinned = next(iter(pins))
    releases = stable_releases(feed)
    by_version = {r["version"]: r for r in releases}
    latest = releases[0]
    if pinned not in by_version:
        raise SystemExit(f"Pinned Flutter {pinned} isn't a stable release")
    newer = [r for r in releases if version_key(r["version"]) > version_key(pinned)]
    security = security_reasons(newer, by_version[pinned], flutter_log, dart_log, advisories) if newer else []
    result = {
        "pinned": pinned,
        "latest": latest["version"],
        "dart": latest["dart_sdk_version"],
        "newer": [r["version"] for r in newer],
        "security": security,
    }
    kind = "Security release: " if security else ""
    result["title"] = f"{kind}Flutter {latest['version']} is out (CI pins {pinned})"
    result["body"] = issue_body(result, pins[pinned])
    return result


def issue_body(result, files):
    lines = [
        f"Flutter {result['latest']} (Dart {result['dart']}) is the newest stable release. "
        f"CI and the APK build pin {result['pinned']}.",
        "",
        "Newer stable releases: " + ", ".join(result["newer"]) + ".",
        "",
    ]
    if result["security"]:
        lines += ["**Security.** Update soon:", ""] + [f"- {reason}" for reason in result["security"]] + [""]
    else:
        lines += ["No security fix found in the changelogs or advisories, so this can wait for a quiet moment.", ""]
    lines += [
        "To update, in one pull request:",
        "",
        f"1. Change `flutter-version` in {', '.join(sorted(set(files)))}.",
        "2. If the Dart version changed, raise `environment.sdk` in `mobile/pubspec.yaml` only when the app needs it.",
        "3. Run `flutter pub get`, `flutter analyze` and the app's tests, and take new goldens from CI if they move.",
        "",
        "Release notes: https://docs.flutter.dev/release/release-notes",
        "",
        "Opened by the weekly Flutter release check (.github/workflows/flutter-release.yml). "
        "It updates this issue while it stays open.",
    ]
    return "\n".join(lines)


def main(argv):
    advisories = []
    for path in argv[1:]:
        try:
            data = json.loads(Path(path).read_text() or "[]")
        except (OSError, json.JSONDecodeError):
            data = []
        advisories += data if isinstance(data, list) else []
    feed = json.loads(fetch(RELEASES))
    result = report(feed, pinned_versions(), fetch(FLUTTER_CHANGELOG), fetch(DART_CHANGELOG), advisories)
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main(sys.argv)
