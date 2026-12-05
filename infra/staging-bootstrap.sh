#!/usr/bin/env bash
# Relentless: staging for SVT tier 2 (TEST-STRATEGY §5.5, SPEC D41). Run once, from your Mac, after
# gcp-bootstrap.sh and neon-bootstrap.sh. Safe to re-run.
#
# Staging holds synthetic users only and can't reach anything of prod's. This creates:
#   - a Neon branch "staging", made schema-only (no rows of prod's data are copied), holding a new,
#     empty database relentless_staging that the API's own migrations build; both roles get new
#     passwords on this branch, so nothing of prod's credentials is kept there
#   - three secrets only staging can read: staging-db-url-app, staging-db-url-migrator and
#     staging-jwt-signing-key (generated here); nothing secret is printed
#   - a service account, relentless-staging, that may read those three secrets and nothing else:
#     no KMS key (staging encrypts with a local phrase), no buckets, no prod secrets
#   - rights for the deployer (GitHub Actions) to deploy the staging service as that account, to
#     mint an identity token to call it (the service is private), and to read Cloud Run's metrics
#   - the GitHub variable GCP_STAGING_SA, which switches on the Staging SVT workflow
#
# The Cloud Run service itself, relentless-api-staging (scale to zero, at most 2 instances), is
# created by the first run of .github/workflows/staging.yml. Idle, it costs nothing.
#
# Needs: gcloud (signed in as a project owner), neonctl (signed in), psql (brew install libpq), gh.
# Usage: infra/staging-bootstrap.sh <gcp-project-id>
set -euo pipefail

PROJECT_ID="${1:?usage: staging-bootstrap.sh <gcp-project-id>}"
REGION="australia-southeast1"
GITHUB_REPO="simon-neilson/relentless"
NEON_NAME="relentless"
BRANCH="staging"
DB="relentless_staging"
OWNER="relentless_owner"
APP="relentless_app"
STAGING_SA="relentless-staging"
DEPLOYER_SA="relentless-deployer"
POOL="github"
PSQL="$(command -v psql || echo /opt/homebrew/opt/libpq/bin/psql)"
[ -x "$PSQL" ] || { echo "psql not found: brew install libpq" >&2; exit 1; }
for tool in gcloud neonctl gh python3 openssl; do
  command -v "$tool" >/dev/null || { echo "$tool not found" >&2; exit 1; }
done

step() { printf '\n== %s\n' "$*"; }
exists() { "$@" >/dev/null 2>&1; }
retry() { local i; for i in 1 2 3 4 5 6; do "$@" >/dev/null 2>&1 && return 0; sleep 5; done; "$@"; }
json() { python3 -I -c "import json,sys; d=json.load(sys.stdin); $1"; }
host_of() { printf '%s' "$1" | sed -E 's|^[a-z]+://([^@]*@)?([^:/?]+).*$|\2|'; }
sa() { echo "$1@$PROJECT_ID.iam.gserviceaccount.com"; }
with_password() {
  # Puts a role and password into a connection string from neonctl, without printing either.
  ROLE="$1" PW="$2" python3 -I -c '
import os, sys, urllib.parse as u
p = u.urlsplit(sys.argv[1])
host = p.hostname + (":" + str(p.port) if p.port else "")
netloc = os.environ["ROLE"] + ":" + u.quote(os.environ["PW"], safe="") + "@" + host
sys.stdout.write(u.urlunsplit((p.scheme, netloc, p.path, p.query, p.fragment)))
' "$3"
}

step "Neon project $NEON_NAME"
ORG_ID="$(neonctl orgs list --output json | json 'print(d[0]["id"] if isinstance(d,list) else d["organizations"][0]["id"])')"
NEON_PROJECT="$(neonctl projects list --org-id "$ORG_ID" --output json | json "print(next((p['id'] for p in (d if isinstance(d,list) else d.get('projects',[])) if p['name']=='$NEON_NAME'), ''))")"
[ -n "$NEON_PROJECT" ] || { echo "Neon project $NEON_NAME not found" >&2; exit 1; }
PROD_HOST="$(host_of "$(neonctl connection-string --project-id "$NEON_PROJECT" --database-name relentless --role-name "$OWNER")")"
echo "project $NEON_PROJECT"

step "Branch $BRANCH (schema only: no data is copied)"
if neonctl branches list --project-id "$NEON_PROJECT" --output json \
    | json "import sys; sys.exit(0 if any(b['name']=='$BRANCH' for b in (d if isinstance(d,list) else d.get('branches',[]))) else 1)"; then
  echo "exists"
else
  neonctl branches create --project-id "$NEON_PROJECT" --name "$BRANCH" --schema-only --output json >/dev/null
  echo "created"
fi

step "New passwords for both roles on $BRANCH (prod's are untouched)"
OWNER_PW="$(neonctl roles reset-password "$OWNER" --project-id "$NEON_PROJECT" --branch "$BRANCH" --output json \
  | json 'print(d.get("password") or d.get("role", {}).get("password", ""))')"
[ -n "$OWNER_PW" ] || { echo "could not reset $OWNER's password on $BRANCH" >&2; exit 1; }
DIRECT="$(neonctl connection-string "$BRANCH" --project-id "$NEON_PROJECT" --database-name relentless --role-name "$OWNER")"
OWNER_URL="$(with_password "$OWNER" "$OWNER_PW" "$DIRECT")"
[ "$(host_of "$OWNER_URL")" != "$PROD_HOST" ] || { echo "$BRANCH resolves to prod's host; stopping" >&2; exit 1; }
APP_PW="$(openssl rand -base64 48 | tr -dc 'A-Za-z0-9' | head -c 40)"
# The branch scales to zero, so the first connection can take a few seconds to wake it.
for attempt in 1 2 3 4 5; do
  PGAPPNAME=relentless-staging "$PSQL" "$OWNER_URL" -qAt -c 'select 1' >/dev/null 2>&1 && break
  [ "$attempt" -lt 5 ] || { echo "could not connect to $BRANCH" >&2; exit 1; }
  sleep 5
done
PGAPPNAME=relentless-staging "$PSQL" "$OWNER_URL" -q -v ON_ERROR_STOP=1 -v app_pw="$APP_PW" <<'SQL'
ALTER ROLE relentless_app PASSWORD :'app_pw';
SQL
echo "done (not shown)"

step "Empty database $DB, built by the API's own migrations"
if ! neonctl databases list --project-id "$NEON_PROJECT" --branch "$BRANCH" --output json \
    | json "import sys; sys.exit(0 if any(x['name']=='$DB' for x in (d if isinstance(d,list) else d.get('databases',[]))) else 1)"; then
  neonctl databases create --project-id "$NEON_PROJECT" --branch "$BRANCH" --name "$DB" --owner-name "$OWNER" >/dev/null
fi
DB_OWNER_URL="$(with_password "$OWNER" "$OWNER_PW" "$(neonctl connection-string "$BRANCH" --project-id "$NEON_PROJECT" --database-name "$DB" --role-name "$OWNER")")"
DB_POOLED="$(neonctl connection-string "$BRANCH" --project-id "$NEON_PROJECT" --database-name "$DB" --role-name "$OWNER" --pooled)"
# The same grants neon-bootstrap.sh gives prod's database, so row-level security and table grants
# behave on staging exactly as on prod.
PGAPPNAME=relentless-staging "$PSQL" "$DB_OWNER_URL" -q -v ON_ERROR_STOP=1 -v db="$DB" <<'SQL'
REVOKE ALL ON DATABASE :"db" FROM PUBLIC;
GRANT CONNECT ON DATABASE :"db" TO relentless_app;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
CREATE SCHEMA IF NOT EXISTS app AUTHORIZATION relentless_owner;
GRANT USAGE ON SCHEMA app TO relentless_app;
ALTER DEFAULT PRIVILEGES FOR ROLE relentless_owner IN SCHEMA app
  REVOKE ALL ON TABLES FROM relentless_app;
ALTER DEFAULT PRIVILEGES FOR ROLE relentless_owner IN SCHEMA app
  GRANT USAGE, SELECT ON SEQUENCES TO relentless_app;
SQL
echo "ready"

step "Secrets only staging can read"
gcloud config set project "$PROJECT_ID" >/dev/null 2>&1
for s in staging-db-url-app staging-db-url-migrator staging-jwt-signing-key; do
  exists gcloud secrets describe "$s" || \
    gcloud secrets create "$s" --replication-policy=user-managed --locations="$REGION" >/dev/null
done
printf '%s' "$DB_OWNER_URL" | gcloud secrets versions add staging-db-url-migrator --data-file=- >/dev/null
with_password "$APP" "$APP_PW" "$DB_POOLED" | gcloud secrets versions add staging-db-url-app --data-file=- >/dev/null
if [ -z "$(gcloud secrets versions list staging-jwt-signing-key --limit=1 --format='value(name)')" ]; then
  openssl rand -base64 64 | tr -d '\n' | gcloud secrets versions add staging-jwt-signing-key --data-file=- >/dev/null
fi
unset OWNER_PW APP_PW OWNER_URL DB_OWNER_URL DB_POOLED DIRECT
echo "stored (not shown)"

step "Service account $STAGING_SA"
exists gcloud iam service-accounts describe "$(sa $STAGING_SA)" || \
  gcloud iam service-accounts create "$STAGING_SA" --display-name="Relentless staging (synthetic data only)"
for s in staging-db-url-app staging-db-url-migrator staging-jwt-signing-key; do
  retry gcloud secrets add-iam-policy-binding "$s" --member="serviceAccount:$(sa $STAGING_SA)" \
    --role=roles/secretmanager.secretAccessor
done

step "The deployer may deploy and call staging, and read Cloud Run's metrics"
PROJECT_NUMBER="$(gcloud projects describe "$PROJECT_ID" --format='value(projectNumber)')"
PRINCIPAL="principalSet://iam.googleapis.com/projects/$PROJECT_NUMBER/locations/global/workloadIdentityPools/$POOL/attribute.repository/$GITHUB_REPO"
retry gcloud iam service-accounts add-iam-policy-binding "$(sa $STAGING_SA)" \
  --member="serviceAccount:$(sa $DEPLOYER_SA)" --role=roles/iam.serviceAccountUser
retry gcloud iam service-accounts add-iam-policy-binding "$(sa $DEPLOYER_SA)" --member="$PRINCIPAL" \
  --role=roles/iam.serviceAccountOpenIdTokenCreator
retry gcloud projects add-iam-policy-binding "$PROJECT_ID" --member="serviceAccount:$(sa $DEPLOYER_SA)" \
  --role=roles/monitoring.viewer --condition=None

step "GitHub variable (not a secret)"
gh variable set GCP_STAGING_SA --repo "$GITHUB_REPO" --body "$(sa $STAGING_SA)"

step "Done"
echo "Neon branch $BRANCH (database $DB), service account $STAGING_SA."
echo "Next: Actions -> Staging SVT -> Run workflow (from main). The first run creates relentless-api-staging."
