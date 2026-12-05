#!/usr/bin/env bash
#
# Records the API's answers again for the phone's test fakes (mobile/test/fixtures/api/), from
# backend's *PhoneFixturesIntegrationTest classes: made-up accounts sent through the real API, against
# Postgres in Docker. Run it when that test fails because the API changed on purpose, then run the
# phone tests that use the fakes (flutter test in mobile/) and fix what they find. Commit the
# recordings with the change.
#
#   tool/record_api_fixtures.sh

set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$repo_root/backend"
# The backend needs Java 25; use it when it's installed but not the default.
if [[ -z "${JAVA_HOME:-}" || ! -x "${JAVA_HOME}/bin/javac" ]] || ! "${JAVA_HOME}/bin/java" -version 2>&1 | grep -q '"25'; then
  for jdk in /usr/lib/jvm/java-25-openjdk-amd64 /usr/lib/jvm/java-25-openjdk-arm64 /opt/jdk25; do
    if [[ -x "$jdk/bin/javac" ]]; then export JAVA_HOME="$jdk"; break; fi
  done
fi
"$repo_root/tool/heavy.sh" ./mvnw -B -q -ntp test -Dtest='*PhoneFixturesIntegrationTest' -Dfixtures.update=true \
  -Djacoco.skip=true -Dspotless.check.skip=true
git -C "$repo_root" status --short -- mobile/test/fixtures/api/
echo "Recorded. Now run the phone tests: (cd mobile && flutter test)"
