#!/usr/bin/env bash
#
# Runs a build command, and runs it once more if it failed while downloading dependencies, such as
# Maven Central answering 429 Too Many Requests (an APK build failed that way on 2 Dec 2026). Any
# other failure fails straight away, so a real build error isn't run twice.
#
#   tool/retry_on_download_error.sh tool/build_phone_apk.sh --publish

set -uo pipefail

if (($# == 0)); then
  echo "Usage: $0 <command> [args...]" >&2
  exit 2
fi

log="$(mktemp)"
trap 'rm -f "$log"' EXIT

"$@" 2>&1 | tee "$log"
status=${PIPESTATUS[0]}
if ((status == 0)); then exit 0; fi

if grep -qE 'Received status code (408|429|5[0-9][0-9])|Could not (GET|HEAD) |Read timed out|Connection reset|error while downloading artifacts' "$log"; then
  echo "::warning::A dependency download failed. Retrying once in 60 seconds."
  sleep 60
  "$@"
  exit $?
fi
exit "$status"
