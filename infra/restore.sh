#!/usr/bin/env bash
# Relentless: restore a backup into the Neon "dev" branch to prove it works (SPEC §10).
#
# It only ever restores into the dev branch, into a scratch database called
# relentless_restore, so neither production nor the dev branch's own database is touched. It:
#   1. downloads the backup's two files from gs://<project>-backups/<folder>/
#   2. unwraps the backup's private key with Cloud KMS (you need decrypt rights on the key;
#      project owners have them)
#   3. decrypts the dump as it streams into Postgres 18's pg_restore, so nothing unencrypted
#      is written to disk
#   4. prints the row count of every table and the latest migration, so you can see it's whole
#   5. drops the scratch database again, unless you pass --keep
#
# Needs: gcloud (signed in), neonctl (signed in), docker, age (brew install age).
# Usage: infra/restore.sh <gcp-project-id> [backup-folder] [--keep]
#   backup-folder  for example nightly/2026-11-29T161700Z; default: the newest nightly or weekly backup
#   --keep         leave relentless_restore on the dev branch so you can look around in it
set -euo pipefail

usage="usage: restore.sh <gcp-project-id> [backup-folder] [--keep]"
PROJECT_ID=""
FOLDER=""
KEEP=""
for arg in "$@"; do
  case "$arg" in
    --keep) KEEP=1 ;;
    -*) echo "$usage" >&2; exit 1 ;;
    *) if [ -z "$PROJECT_ID" ]; then PROJECT_ID="$arg"; elif [ -z "$FOLDER" ]; then FOLDER="$arg"; else echo "$usage" >&2; exit 1; fi ;;
  esac
done
[ -n "$PROJECT_ID" ] || { echo "$usage" >&2; exit 1; }

BUCKET="gs://$PROJECT_ID-backups"
REGION="australia-southeast1"
KMS_KEY="projects/$PROJECT_ID/locations/$REGION/keyRings/relentless/cryptoKeys/field-encryption"
NEON_NAME="relentless"
BRANCH="dev"
OWNER="relentless_owner"
SCRATCH_DB="relentless_restore"
PG_IMAGE="postgres:18-alpine"

for tool in gcloud neonctl docker age; do
  command -v "$tool" >/dev/null || { echo "$tool not found" >&2; exit 1; }
done

WORK="$(mktemp -d)"
NEON_PROJECT=""
SCRATCH_MADE=""
drop_scratch() {
  neonctl databases delete "$SCRATCH_DB" --project-id "$NEON_PROJECT" --branch "$BRANCH" >/dev/null 2>&1 || true
}
# Also runs when a step fails, so a half-restored copy of real data is never left behind.
cleanup() {
  rm -rf "$WORK"
  if [ -n "$SCRATCH_MADE" ]; then drop_scratch; fi
}
trap cleanup EXIT

step() { printf '\n== %s\n' "$*"; }
json() { python3 -I -c "import json,sys; d=json.load(sys.stdin); $1"; }
host_of() { printf '%s' "$1" | sed -E 's|^[a-z]+://([^@]*@)?([^:/?]+).*$|\2|'; }
# Runs a Postgres 18 client tool against the URL in $TARGET_URL, which is never printed.
pg() { docker run --rm -i -e TARGET_URL -e TOC -e PGCONNECT_TIMEOUT=30 "$PG_IMAGE" sh -c "$1"; }

step "Backup to restore"
if [ -z "$FOLDER" ]; then
  # The newest of the nightly and weekly backups, by the timestamp that names its folder.
  # Either folder may not exist yet, so neither listing may fail the script.
  FOLDER="$( { gcloud storage ls "$BUCKET/nightly/" 2>/dev/null || true; gcloud storage ls "$BUCKET/weekly/" 2>/dev/null || true; } | sed -E "s|^$BUCKET/||; s|/$||" \
    | awk -F/ '{ print $2 "\t" $0 }' | sort | tail -1 | cut -f2)"
  [ -n "$FOLDER" ] || { echo "no backups under $BUCKET/nightly/ or $BUCKET/weekly/" >&2; exit 1; }
fi
FOLDER="${FOLDER%/}"
echo "$BUCKET/$FOLDER/"
gcloud storage cp "$BUCKET/$FOLDER/relentless.key.enc" "$BUCKET/$FOLDER/relentless.dump.age" "$WORK/" \
  --no-user-output-enabled
echo "downloaded (the dump is still encrypted)"

step "Neon $BRANCH branch"
ORG_ID="$(neonctl orgs list --output json | json 'print(d[0]["id"] if isinstance(d,list) else d["organizations"][0]["id"])')"
NEON_PROJECT="$(neonctl projects list --org-id "$ORG_ID" --output json | json "print(next((p['id'] for p in (d if isinstance(d,list) else d.get('projects',[])) if p['name']=='$NEON_NAME'), ''))")"
[ -n "$NEON_PROJECT" ] || { echo "Neon project $NEON_NAME not found" >&2; exit 1; }
# Belt and braces: the dev branch must be a different server from production's.
PROD_HOST="$(host_of "$(neonctl connection-string --project-id "$NEON_PROJECT" --database-name relentless --role-name "$OWNER")")"
DEV_URL="$(neonctl connection-string "$BRANCH" --project-id "$NEON_PROJECT" --database-name relentless --role-name "$OWNER")"
[ -n "$PROD_HOST" ] && [ "$(host_of "$DEV_URL")" != "$PROD_HOST" ] || {
  echo "the $BRANCH branch resolves to production's host; refusing to restore" >&2; exit 1; }
echo "project $NEON_PROJECT, branch $BRANCH (not production)"

step "Scratch database $SCRATCH_DB"
drop_scratch
neonctl databases create --project-id "$NEON_PROJECT" --branch "$BRANCH" --name "$SCRATCH_DB" \
  --owner-name "$OWNER" >/dev/null
SCRATCH_MADE=1
TARGET_URL="$(neonctl connection-string "$BRANCH" --project-id "$NEON_PROJECT" --database-name "$SCRATCH_DB" --role-name "$OWNER")"
[ "$(host_of "$TARGET_URL")" != "$PROD_HOST" ] || { echo "refusing to restore into production" >&2; exit 1; }
export TARGET_URL
unset DEV_URL
docker pull --quiet "$PG_IMAGE" >/dev/null
# The branch scales to zero, so the first connection can take a few seconds to wake it.
for attempt in 1 2 3 4 5; do
  if pg 'psql "$TARGET_URL" -qAt -c "select 1"' >/dev/null 2>&1; then break; fi
  [ "$attempt" -lt 5 ] || { echo "could not connect to the $BRANCH branch" >&2; exit 1; }
  sleep 5
done
# The dump grants table rights to the app role. Roles aren't part of a database dump, so make
# sure it exists here, as a role that can't log in.
pg 'psql "$TARGET_URL" -q -v ON_ERROR_STOP=1' <<'SQL'
DO $$
BEGIN
  IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'relentless_app') THEN
    CREATE ROLE relentless_app NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT;
  END IF;
END
$$;
SQL
echo "created, empty"

step "Decrypt and restore (pg_restore, Postgres 18)"
IDENTITY="$(gcloud kms decrypt --key="$KMS_KEY" --ciphertext-file="$WORK/relentless.key.enc" --plaintext-file=-)"
decrypt() { age --decrypt --identity <(printf '%s\n' "$IDENTITY") "$WORK/relentless.dump.age"; }
# Neon keeps default privileges for its own cloud_admin role in every database. No other role
# may set those, and a new Neon database already has them, so they're left out of the restore.
# Everything else in the dump is restored: the list below is its table of contents, not data.
TOC="$(decrypt | pg 'exec pg_restore --list' | grep -vE ' DEFAULT ACL .* cloud_admin$')"
export TOC
decrypt | pg 'printf "%s\n" "$TOC" > /tmp/toc
  exec pg_restore --dbname="$TARGET_URL" --no-password --exit-on-error --single-transaction --use-list=/tmp/toc'
unset IDENTITY TOC
echo "restored"

step "What came back: rows per table"
pg 'psql "$TARGET_URL" -qAt -F "  " -v ON_ERROR_STOP=1' <<'SQL'
select rpad(table_schema || '.' || table_name, 40),
       (xpath('/row/n/text()', query_to_xml(
          format('select count(*) as n from %I.%I', table_schema, table_name), false, true, '')))[1]::text
from information_schema.tables
where table_type = 'BASE TABLE' and table_schema not in ('pg_catalog', 'information_schema')
order by 1;
select 'latest migration: ' || coalesce(
  (select version || ' ' || description from app.flyway_schema_history
   where success order by installed_rank desc limit 1), 'none');
SQL

step "Done"
if [ -n "$KEEP" ]; then
  SCRATCH_MADE=""
  echo "Kept $SCRATCH_DB on the $BRANCH branch. It holds real data: drop it when you've finished:"
  echo "  neonctl databases delete $SCRATCH_DB --project-id $NEON_PROJECT --branch $BRANCH"
else
  echo "Restore worked; $SCRATCH_DB is dropped again. Pass --keep to look around in it."
fi
