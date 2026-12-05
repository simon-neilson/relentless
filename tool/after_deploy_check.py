#!/usr/bin/env python3
"""The after-deploy check (TEST-STRATEGY §5.7, D41): signs in as the made-up check account, reads
Today, and asks the server how each service it depends on is doing.

It fails when sign-in, the database, field encryption or Today's reads fail. The AI service is
checked through the Models API, which costs nothing; if it's down the check fails too, but nothing
is rolled back: a deploy is never undone by this check.

Prints only service names, states and timings: the account holds no data, and nothing it reads is
printed. Signs out at the end so sessions don't pile up.

Usage: BASE_URL=... CHECK_ACCOUNT_EMAIL=... CHECK_ACCOUNT_PASSWORD=... tool/after_deploy_check.py
Writes a Markdown summary to $GITHUB_STEP_SUMMARY when it's set.
"""

import datetime
import json
import os
import sys
import time
import urllib.error
import urllib.request

BASE = os.environ["BASE_URL"].rstrip("/")
MUST_BE_OK = {"DATABASE", "ENCRYPTION", "AI_SERVICE"}
HEALTHY = {"OK", "SLOW"}


def call(method, path, token=None, body=None, attempts=3):
    data = None if body is None else json.dumps(body).encode()
    headers = {"Accept": "application/json"}
    if data is not None:
        headers["Content-Type"] = "application/json"
    if token:
        headers["Authorization"] = f"Bearer {token}"
    for attempt in range(1, attempts + 1):
        request = urllib.request.Request(BASE + path, data=data, headers=headers, method=method)
        started = time.monotonic()
        try:
            with urllib.request.urlopen(request, timeout=30) as response:
                text = response.read().decode() or "null"
                return response.status, json.loads(text), int((time.monotonic() - started) * 1000)
        except urllib.error.HTTPError as e:
            if e.code < 500 or attempt == attempts:
                return e.code, None, int((time.monotonic() - started) * 1000)
        except (urllib.error.URLError, TimeoutError):
            if attempt == attempts:
                return 0, None, int((time.monotonic() - started) * 1000)
        time.sleep(5 * attempt)
    return 0, None, 0


def main():
    rows = []
    failures = []

    def step(name, status, ms, ok):
        rows.append((name, "ok" if ok else f"FAILED ({status})", ms))
        if not ok:
            failures.append(name)

    status, tokens, ms = call(
        "POST",
        "/api/v1/auth/login",
        body={"email": os.environ["CHECK_ACCOUNT_EMAIL"], "password": os.environ["CHECK_ACCOUNT_PASSWORD"]},
    )
    step("Sign in", status, ms, status == 200 and tokens and tokens.get("accessToken"))
    if failures:
        return report(rows, failures, [])
    token = tokens["accessToken"]

    today = datetime.datetime.now(datetime.timezone.utc).date().isoformat()
    for name, path in (("Today layout", "/api/v1/today/layout"), ("Today's figures", f"/api/v1/stats/days/{today}")):
        status, _, ms = call("GET", path, token)
        step(name, status, ms, status == 200)

    status, health, ms = call("GET", "/api/v1/health", token)
    step("Connection health", status, ms, status == 200 and health is not None)
    services = []
    for service in (health or {}).get("services", []):
        key, state = service.get("key"), service.get("state")
        services.append((key, state, service.get("reason"), service.get("latencyMs")))
        if key in MUST_BE_OK and state not in HEALTHY:
            failures.append(f"{key} is {state} ({service.get('reason')})")

    call("POST", "/api/v1/auth/logout", token, {"refreshToken": tokens.get("refreshToken")}, attempts=1)
    return report(rows, failures, services)


def report(rows, failures, services):
    lines = ["## After-deploy check", "", "| Step | Result | Time |", "|---|---|---|"]
    lines += [f"| {name} | {result} | {ms} ms |" for name, result, ms in rows]
    if services:
        lines += ["", "| Service | State | Reason | Time |", "|---|---|---|---|"]
        for key, state, reason, latency in services:
            lines.append(f"| {key} | {state} | {reason or ''} | {'' if latency is None else f'{latency} ms'} |")
    lines += ["", "Passed." if not failures else "Failed: " + "; ".join(failures) + "."]
    text = "\n".join(lines) + "\n"
    print(text)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as f:
            f.write(text)
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
