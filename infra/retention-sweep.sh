#!/usr/bin/env bash
# Relentless: the nightly retention sweep (SPEC §9.5, §8.6).
#
# Deletes data that has outlived its retention period. The rules are the SQL files in
# backend/src/main/resources/db/retention/, run in name order, each in its own transaction.
# They run as the database owner, because row-level security stops the app's own role from
# reaching across users. Only "DELETE n" counts are printed, never data.
#
# Run nightly by .github/workflows/backup.yml, after the backup has succeeded.
#
# Needs: gcloud (signed in), docker.
# Usage: GCP_PROJECT_ID=... infra/retention-sweep.sh [--dry-run]
#   --dry-run          show what each rule would delete, then roll it back
#   SWEEP_TARGET_URL   sweep this database instead of production (used for rehearsals)
set -euo pipefail

PROJECT_ID="${GCP_PROJECT_ID:?set GCP_PROJECT_ID}"
DRY_RUN=""
case "${1:-}" in
  "") ;;
  --dry-run) DRY_RUN=1 ;;
  *) echo "usage: retention-sweep.sh [--dry-run]" >&2; exit 1 ;;
esac
RULES_DIR="$(cd "$(dirname "$0")/../backend/src/main/resources/db/retention" && pwd)"
PG_IMAGE="postgres:18-alpine"

for tool in gcloud docker; do
  command -v "$tool" >/dev/null || { echo "$tool not found" >&2; exit 1; }
done

step() { printf '\n== %s\n' "$*"; }
# Hides a value in GitHub Actions logs from here on. Does nothing elsewhere.
mask() { if [ -n "${GITHUB_ACTIONS:-}" ]; then printf '::add-mask::%s\n' "$1"; fi; }

step "Connection string"
if [ -n "${SWEEP_TARGET_URL:-}" ]; then
  DB_URL="$SWEEP_TARGET_URL"
  echo "using SWEEP_TARGET_URL (not shown)"
else
  DB_URL="$(gcloud secrets versions access latest --secret=db-url-migrator --project="$PROJECT_ID")"
  echo "read db-url-migrator from Secret Manager (not shown)"
fi
mask "$DB_URL"
DB_PASSWORD="$(printf '%s' "$DB_URL" | sed -nE 's|^[a-z]+://[^:/@]+:([^@]+)@.*$|\1|p')"
if [ -n "$DB_PASSWORD" ]; then mask "$DB_PASSWORD"; fi
unset DB_PASSWORD
export DB_URL

# The database scales to zero, so the first connection can take a few seconds to wake it.
step "Wake the database"
docker pull --quiet "$PG_IMAGE" >/dev/null
for attempt in 1 2 3 4 5; do
  if docker run --rm -e DB_URL -e PGCONNECT_TIMEOUT=30 "$PG_IMAGE" \
      sh -c 'psql "$DB_URL" -qAt -c "select 1"' >/dev/null 2>&1; then
    echo "database is up"
    break
  fi
  [ "$attempt" -lt 5 ] || { echo "could not connect to the database" >&2; exit 1; }
  sleep 5
done

END="commit;"
if [ -n "$DRY_RUN" ]; then END="rollback;"; fi
for rule in "$RULES_DIR"/*.sql; do
  step "$(basename "$rule")${DRY_RUN:+ (dry run)}"
  # psql's errors go to stderr and stop the sweep; its "DELETE n" lines are shown.
  output="$({ echo "begin;"; cat "$rule"; echo; echo "$END"; } \
    | docker run --rm -i -e DB_URL -e PGCONNECT_TIMEOUT=30 "$PG_IMAGE" \
        sh -c 'exec psql "$DB_URL" --no-psqlrc -v ON_ERROR_STOP=1 -f -')"
  printf '%s\n' "$output" | grep -vE '^(BEGIN|COMMIT|ROLLBACK)$' || true
done

step "Done"
if [ -n "$DRY_RUN" ]; then echo "Dry run: nothing was deleted."; else echo "Sweep finished."; fi
