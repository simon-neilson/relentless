#!/usr/bin/env bash
# Relentless: one encrypted database backup to Cloud Storage (SPEC §10, §9.5).
#
# Run nightly by .github/workflows/backup.yml as the relentless-backup service account. It:
#   1. reads the owner connection string from Secret Manager (db-url-migrator); never printed
#   2. dumps the database with Postgres 18's pg_dump (custom format), from the postgres:18 image
#   3. encrypts the dump as it streams, so nothing unencrypted is written to disk:
#        - a fresh age key pair is made for this backup alone
#        - the dump is encrypted to the public key
#        - the private key is encrypted (wrapped) by the Cloud KMS key and stored beside the dump
#   4. uploads both files to gs://<project>-backups/<prefix>/<UTC timestamp>/ (create-only)
#
# Only someone who may decrypt with the KMS key can read a backup. The backup account may only
# encrypt with it and only add files to the bucket, so it can't read or remove older backups.
# The bucket deletes files after 30 days. Restore with infra/restore.sh.
#
# Needs: gcloud (signed in), docker, age, curl.
# Usage: GCP_PROJECT_ID=... GCP_KMS_KEY=... infra/backup.sh
#   BACKUP_PREFIX      folder in the bucket; default "weekly" on Sundays (UTC), else "nightly"
#   BACKUP_SOURCE_URL  dump this database instead of production (used to rehearse on the dev branch)
set -euo pipefail

PROJECT_ID="${GCP_PROJECT_ID:?set GCP_PROJECT_ID}"
KMS_KEY="${GCP_KMS_KEY:?set GCP_KMS_KEY to the full KMS key name}"
# Sunday's backup is the week's: it goes in weekly/, kept 4 weeks; the rest in nightly/, kept 7 days
# (SPEC §9.5, lifecycle rules in infra/gcp-bootstrap.sh).
if [ "$(date -u +%u)" = 7 ]; then DEFAULT_PREFIX=weekly; else DEFAULT_PREFIX=nightly; fi
PREFIX="${BACKUP_PREFIX:-$DEFAULT_PREFIX}"
BUCKET="gs://$PROJECT_ID-backups"
PG_IMAGE="postgres:18-alpine"
STAMP="$(date -u +%Y-%m-%dT%H%M%SZ)"
DEST="$BUCKET/$PREFIX/$STAMP"

for tool in gcloud docker age age-keygen; do
  command -v "$tool" >/dev/null || { echo "$tool not found" >&2; exit 1; }
done

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

step() { printf '\n== %s\n' "$*"; }
# Hides a value in GitHub Actions logs from here on. Does nothing elsewhere.
mask() { if [ -n "${GITHUB_ACTIONS:-}" ]; then printf '::add-mask::%s\n' "$1"; fi; }

step "Connection string"
if [ -n "${BACKUP_SOURCE_URL:-}" ]; then
  DB_URL="$BACKUP_SOURCE_URL"
  echo "using BACKUP_SOURCE_URL (not shown)"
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

step "One-off key pair, private key wrapped by Cloud KMS"
IDENTITY="$(age-keygen 2>/dev/null)"
RECIPIENT="$(printf '%s\n' "$IDENTITY" | age-keygen -y)"
printf '%s\n' "$IDENTITY" | gcloud kms encrypt --key="$KMS_KEY" \
  --plaintext-file=- --ciphertext-file="$WORK/relentless.key.enc"
unset IDENTITY

step "pg_dump (Postgres 18, custom format), encrypted as it streams"
docker run --rm -e DB_URL -e PGCONNECT_TIMEOUT=30 "$PG_IMAGE" \
    sh -c 'exec pg_dump --dbname="$DB_URL" --format=custom --no-password' \
  | age --recipient "$RECIPIENT" --output "$WORK/relentless.dump.age"
unset DB_URL
SIZE="$(wc -c < "$WORK/relentless.dump.age" | tr -d ' ')"
# An empty database still dumps to a few kilobytes; anything tiny means the dump was cut short.
[ "$SIZE" -gt 1024 ] || { echo "encrypted dump is only $SIZE bytes; refusing to upload" >&2; exit 1; }
echo "encrypted dump: $SIZE bytes"

# Uploads straight to the Cloud Storage JSON API. "gcloud storage cp" first looks up the
# destination object, which the backup account isn't allowed to do: it may only create files.
# The key goes first, so a dump never sits in the bucket without the key that opens it.
# ifGenerationMatch=0 means "only if no such file exists": a backup is never overwritten.
step "Upload to $DEST/"
TOKEN="$(gcloud auth print-access-token)"
mask "$TOKEN"
for file in relentless.key.enc relentless.dump.age; do
  status="$(curl --silent --show-error --output /dev/null --write-out '%{http_code}' \
    --retry 3 --retry-all-errors --max-time 600 \
    --header "Authorization: Bearer $TOKEN" --header "Content-Type: application/octet-stream" \
    --data-binary "@$WORK/$file" \
    "https://storage.googleapis.com/upload/storage/v1/b/$PROJECT_ID-backups/o?uploadType=media&ifGenerationMatch=0&name=$PREFIX%2F$STAMP%2F$file")"
  [ "$status" = 200 ] || { echo "upload of $file failed (HTTP $status)" >&2; exit 1; }
  echo "uploaded $file"
done
unset TOKEN

step "Done"
echo "Backup:  $DEST/"
echo "Restore: infra/restore.sh $PROJECT_ID $PREFIX/$STAMP"
