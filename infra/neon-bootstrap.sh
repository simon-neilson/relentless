#!/usr/bin/env bash
# Relentless: Neon Postgres bootstrap (SPEC §10, §9.3). Run gcp-bootstrap.sh first; it creates the secrets.
#
# Creates the Neon project "relentless" in AWS Sydney with:
#   - database "relentless", owned by relentless_owner (used only for migrations and backups)
#   - relentless_app: a plain login role, deliberately NOT a Neon admin (neon_superuser), that
#     can only read and write tables in the "app" schema
#   - a "dev" branch for throwaway testing
# Then writes two connection strings straight into Google Secret Manager:
#   db-url-migrator  direct connection as relentless_owner (Flyway needs a session, not a pool)
#   db-url-app       pooled connection as relentless_app
# Nothing secret is printed.
#
# Needs: neonctl (signed in), gcloud (signed in), psql (brew install libpq).
# Safe to re-run.
# Usage: infra/neon-bootstrap.sh <gcp-project-id>
set -euo pipefail

GCP_PROJECT="${1:?usage: neon-bootstrap.sh <gcp-project-id>}"
NAME="relentless"
REGION_ID="aws-ap-southeast-2"
DB="relentless"
OWNER="relentless_owner"
APP="relentless_app"
PSQL="$(command -v psql || echo /opt/homebrew/opt/libpq/bin/psql)"
[ -x "$PSQL" ] || { echo "psql not found: brew install libpq" >&2; exit 1; }

step() { printf '\n== %s\n' "$*"; }
json() { python3 -I -c "import json,sys; d=json.load(sys.stdin); $1"; }

ORG_ID="$(neonctl orgs list --output json | json 'print(d[0]["id"] if isinstance(d,list) else d["organizations"][0]["id"])')"

step "Neon project $NAME (Sydney)"
PROJECT="$(neonctl projects list --org-id "$ORG_ID" --output json | json "print(next((p['id'] for p in (d if isinstance(d,list) else d.get('projects',[])) if p['name']=='$NAME'), ''))")"
if [ -z "$PROJECT" ]; then
  PROJECT="$(neonctl projects create --org-id "$ORG_ID" --name "$NAME" --region-id "$REGION_ID" \
    --database "$DB" --role "$OWNER" --output json | json 'print(d["project"]["id"])')"
  echo "created $PROJECT"
else
  echo "exists $PROJECT"
fi

step "dev branch"
if ! neonctl branches list --project-id "$PROJECT" --output json | json "import sys; sys.exit(0 if any(b['name']=='dev' for b in (d if isinstance(d,list) else d.get('branches',[]))) else 1)"; then
  neonctl branches create --project-id "$PROJECT" --name dev --output json >/dev/null
  echo "created"
else
  echo "exists"
fi

step "Owner connection -> Secret Manager db-url-migrator (direct, not shown)"
OWNER_URL="$(neonctl connection-string --project-id "$PROJECT" --database-name "$DB" --role-name "$OWNER")"
printf '%s' "$OWNER_URL" | gcloud secrets versions add db-url-migrator --project="$GCP_PROJECT" --data-file=- >/dev/null

step "Restricted app role $APP"
APP_PW="$(openssl rand -base64 48 | tr -dc 'A-Za-z0-9' | head -c 40)"
PGAPPNAME=relentless-bootstrap "$PSQL" "$OWNER_URL" -q -v ON_ERROR_STOP=1 -v app_pw="$APP_PW" <<'SQL'
DO $$
BEGIN
  IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'relentless_app') THEN
    CREATE ROLE relentless_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT;
  END IF;
END
$$;
ALTER ROLE relentless_app PASSWORD :'app_pw';
REVOKE ALL ON DATABASE relentless FROM PUBLIC;
GRANT CONNECT ON DATABASE relentless TO relentless_app;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
CREATE SCHEMA IF NOT EXISTS app AUTHORIZATION relentless_owner;
GRANT USAGE ON SCHEMA app TO relentless_app;
-- New tables give the app role nothing: each migration grants only what the app uses, so a
-- table it forgets is unreachable rather than wide open (backend/README.md, "Table grants").
ALTER DEFAULT PRIVILEGES FOR ROLE relentless_owner IN SCHEMA app
  REVOKE ALL ON TABLES FROM relentless_app;
ALTER DEFAULT PRIVILEGES FOR ROLE relentless_owner IN SCHEMA app
  GRANT USAGE, SELECT ON SEQUENCES TO relentless_app;
ALTER ROLE relentless_app SET search_path = app;
SQL
echo "ready"

step "App connection -> Secret Manager db-url-app (pooled, not shown)"
POOLED_URL="$(neonctl connection-string --project-id "$PROJECT" --database-name "$DB" --role-name "$OWNER" --pooled)"
APP_PW="$APP_PW" python3 -I -c '
import os, sys, urllib.parse as u
p = u.urlsplit(sys.argv[1])
host = p.hostname + (":" + str(p.port) if p.port else "")
netloc = "relentless_app:" + u.quote(os.environ["APP_PW"], safe="") + "@" + host
sys.stdout.write(u.urlunsplit((p.scheme, netloc, p.path, p.query, p.fragment)))
' "$POOLED_URL" | gcloud secrets versions add db-url-app --project="$GCP_PROJECT" --data-file=- >/dev/null
unset APP_PW OWNER_URL POOLED_URL

step "Done"
echo "Neon project: $PROJECT (region $REGION_ID), database $DB, roles $OWNER and $APP, branch dev"
