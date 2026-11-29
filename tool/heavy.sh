#!/usr/bin/env bash
# Shared build queue for parallel Claude Code sessions on one machine.
# Runs a heavy command (mvn, gradle, flutter test, Testcontainers) only when one of
# $RELENTLESS_HEAVY_SLOTS slots is free, at low CPU priority, so the machine stays responsive.
# Usage: tool/heavy.sh <command> [args...]
set -u
SLOTS="${RELENTLESS_HEAVY_SLOTS:-3}"
DIR=/tmp/relentless-heavy
mkdir -p "$DIR"
slot=""
waited=0
while [ -z "$slot" ]; do
  for i in $(seq 1 "$SLOTS"); do
    d="$DIR/slot$i"
    if mkdir "$d" 2>/dev/null; then slot="$d"; break; fi
    pid="$(cat "$d/pid" 2>/dev/null || true)"
    # Reclaim a slot whose owner has died.
    if [ -n "$pid" ] && ! kill -0 "$pid" 2>/dev/null; then rm -rf "$d"; fi
  done
  if [ -z "$slot" ]; then
    [ $((waited % 60)) -eq 0 ] && echo "heavy.sh: all $SLOTS build slots busy, waiting (${waited}s)" >&2
    sleep 5; waited=$((waited + 5))
  fi
done
echo $$ > "$slot/pid"
trap 'rm -rf "$slot"' EXIT INT TERM
nice -n 10 "$@"
