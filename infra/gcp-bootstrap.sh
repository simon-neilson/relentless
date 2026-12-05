#!/usr/bin/env bash
# Relentless: Google Cloud bootstrap for the budget hosting setup (SPEC §10).
#
# Creates, in australia-southeast1 (Sydney):
#   - the project, linked to your billing account, plus an A$20 monthly budget with alerts
#   - an Artifact Registry Docker repo (keeps the 5 newest images)
#   - service accounts: relentless-runtime (Cloud Run), relentless-deployer (GitHub
#     Actions deploys) and relentless-backup (nightly backups)
#   - keyless GitHub -> Google Cloud access (Workload Identity Federation), limited to
#     the simon-neilson/relentless repo and its main branch
#   - a Cloud KMS key for field-level encryption of sensitive health data (rotates every 90 days);
#     the backup account may encrypt with it, to wrap each nightly backup's own key
#   - storage buckets for exports (files deleted after 7 days), backups (7 nightly and 4 weekly kept)
#     and cold storage of old sealed values (D68), which the Cloud Run service may read and write
#   - empty secrets: anthropic-api-key, db-url-app, db-url-migrator; and jwt-signing-key,
#     which is generated here and never printed
#   - GitHub repository variables (no secrets) used by the deploy workflow
#
# Safe to re-run: every step skips what already exists.
# Usage: infra/gcp-bootstrap.sh <project-id> <billing-account-id>
set -euo pipefail

PROJECT_ID="${1:?usage: gcp-bootstrap.sh <project-id> <billing-account-id>}"
BILLING_ACCOUNT="${2:?usage: gcp-bootstrap.sh <project-id> <billing-account-id>}"
REGION="australia-southeast1"
GITHUB_REPO="simon-neilson/relentless"
# GitHub's numeric IDs for the repo and its owner. Unlike the names, they never pass to someone
# else, even if the repo or account is renamed or deleted and the name is taken.
GITHUB_REPO_ID="1476231044"
GITHUB_OWNER_ID="5627679"
AR_REPO="relentless"
POOL="github"
PROVIDER="github-oidc"
KEYRING="relentless"
KEY="field-encryption"
RUNTIME_SA="relentless-runtime"
DEPLOYER_SA="relentless-deployer"
BACKUP_SA="relentless-backup"
BUDGET_NAME="Relentless monthly"

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

step() { printf '\n== %s\n' "$*"; }
exists() { "$@" >/dev/null 2>&1; }
retry() { local i; for i in 1 2 3 4 5 6; do "$@" >/dev/null 2>&1 && return 0; sleep 5; done; "$@"; }
sa() { echo "$1@$PROJECT_ID.iam.gserviceaccount.com"; }

step "Project $PROJECT_ID"
exists gcloud projects describe "$PROJECT_ID" || gcloud projects create "$PROJECT_ID" --name="Relentless"
gcloud billing projects link "$PROJECT_ID" --billing-account="$BILLING_ACCOUNT" >/dev/null
gcloud config set project "$PROJECT_ID" >/dev/null 2>&1
PROJECT_NUMBER="$(gcloud projects describe "$PROJECT_ID" --format='value(projectNumber)')"

step "APIs"
gcloud services enable \
  run.googleapis.com artifactregistry.googleapis.com secretmanager.googleapis.com \
  cloudkms.googleapis.com iam.googleapis.com iamcredentials.googleapis.com sts.googleapis.com \
  storage.googleapis.com logging.googleapis.com monitoring.googleapis.com \
  clouderrorreporting.googleapis.com billingbudgets.googleapis.com cloudresourcemanager.googleapis.com

step "Budget: A\$20 a month, alerts at 50%, 90%, 100% and forecast 100%"
# A newly enabled billing API can take a few minutes to accept calls, so retry for up to 3 minutes.
budget_exists() {
  gcloud billing budgets list --billing-account="$BILLING_ACCOUNT" --format='value(displayName)' 2>/dev/null \
    | grep -qx "$BUDGET_NAME"
}
for attempt in $(seq 1 12); do
  budget_exists && break
  gcloud billing budgets create --billing-account="$BILLING_ACCOUNT" --display-name="$BUDGET_NAME" \
    --budget-amount=20AUD --filter-projects="projects/$PROJECT_ID" \
    --threshold-rule=percent=0.5 --threshold-rule=percent=0.9 --threshold-rule=percent=1.0 \
    --threshold-rule=percent=1.0,basis=forecasted-spend >/dev/null 2>&1 && break
  echo "  billing API not ready yet (attempt $attempt of 12), retrying in 15 s"
  sleep 15
done
budget_exists || { echo "Could not create the budget; re-run this script in a few minutes." >&2; exit 1; }
echo "budget in place"

step "Artifact Registry"
exists gcloud artifacts repositories describe "$AR_REPO" --location="$REGION" || \
  gcloud artifacts repositories create "$AR_REPO" --repository-format=docker --location="$REGION" \
    --description="Relentless container images"
cat > "$TMP/cleanup.json" <<'JSON'
[
  {"name": "keep-newest-5", "action": {"type": "Keep"}, "mostRecentVersions": {"keepCount": 5}},
  {"name": "delete-older", "action": {"type": "Delete"}, "condition": {"tagState": "any", "olderThan": "86400s"}}
]
JSON
gcloud artifacts repositories set-cleanup-policies "$AR_REPO" --location="$REGION" \
  --policy="$TMP/cleanup.json" --no-dry-run >/dev/null

step "Service accounts"
for entry in "$RUNTIME_SA|Relentless API runtime" "$DEPLOYER_SA|GitHub Actions deploys" "$BACKUP_SA|Nightly database backups"; do
  name="${entry%%|*}"; desc="${entry#*|}"
  exists gcloud iam service-accounts describe "$(sa "$name")" || \
    gcloud iam service-accounts create "$name" --display-name="$desc"
done
retry gcloud projects add-iam-policy-binding "$PROJECT_ID" --member="serviceAccount:$(sa $DEPLOYER_SA)" \
  --role=roles/run.admin --condition=None
retry gcloud artifacts repositories add-iam-policy-binding "$AR_REPO" --location="$REGION" \
  --member="serviceAccount:$(sa $DEPLOYER_SA)" --role=roles/artifactregistry.writer
retry gcloud iam service-accounts add-iam-policy-binding "$(sa $RUNTIME_SA)" \
  --member="serviceAccount:$(sa $DEPLOYER_SA)" --role=roles/iam.serviceAccountUser
# Lets a failed nightly job write the log entry that sets off the error alert email.
retry gcloud projects add-iam-policy-binding "$PROJECT_ID" --member="serviceAccount:$(sa $BACKUP_SA)" \
  --role=roles/logging.logWriter --condition=None

step "Workload Identity Federation (GitHub main branch only)"
exists gcloud iam workload-identity-pools describe "$POOL" --location=global || \
  gcloud iam workload-identity-pools create "$POOL" --location=global --display-name="GitHub Actions"
# Only this repo's main branch, matched by its numeric IDs as well as its name. Re-running
# updates an existing provider to this condition.
CONDITION="assertion.repository_id=='$GITHUB_REPO_ID' && assertion.repository_owner_id=='$GITHUB_OWNER_ID'"
CONDITION="$CONDITION && assertion.repository=='$GITHUB_REPO' && assertion.ref=='refs/heads/main'"
if exists gcloud iam workload-identity-pools providers describe "$PROVIDER" --location=global --workload-identity-pool="$POOL"; then
  gcloud iam workload-identity-pools providers update-oidc "$PROVIDER" --location=global \
    --workload-identity-pool="$POOL" --attribute-condition="$CONDITION" >/dev/null
else
  gcloud iam workload-identity-pools providers create-oidc "$PROVIDER" --location=global \
    --workload-identity-pool="$POOL" --display-name="GitHub OIDC" \
    --issuer-uri="https://token.actions.githubusercontent.com" \
    --attribute-mapping="google.subject=assertion.sub,attribute.repository=assertion.repository,attribute.ref=assertion.ref" \
    --attribute-condition="$CONDITION"
fi
PRINCIPAL="principalSet://iam.googleapis.com/projects/$PROJECT_NUMBER/locations/global/workloadIdentityPools/$POOL/attribute.repository/$GITHUB_REPO"
for name in $DEPLOYER_SA $BACKUP_SA; do
  retry gcloud iam service-accounts add-iam-policy-binding "$(sa $name)" --member="$PRINCIPAL" \
    --role=roles/iam.workloadIdentityUser
done

step "Cloud KMS key for field-level encryption"
exists gcloud kms keyrings describe "$KEYRING" --location="$REGION" || \
  gcloud kms keyrings create "$KEYRING" --location="$REGION"
exists gcloud kms keys describe "$KEY" --keyring="$KEYRING" --location="$REGION" || \
  gcloud kms keys create "$KEY" --keyring="$KEYRING" --location="$REGION" --purpose=encryption \
    --rotation-period=90d --next-rotation-time="$(date -u -v+90d +%Y-%m-%dT%H:%M:%SZ)"
retry gcloud kms keys add-iam-policy-binding "$KEY" --keyring="$KEYRING" --location="$REGION" \
  --member="serviceAccount:$(sa $RUNTIME_SA)" --role=roles/cloudkms.cryptoKeyEncrypterDecrypter
# The nightly backup wraps each backup's own key with this key. Encrypt only: the backup
# account can't decrypt, so it can't read older backups. Restoring needs a project owner.
retry gcloud kms keys add-iam-policy-binding "$KEY" --keyring="$KEYRING" --location="$REGION" \
  --member="serviceAccount:$(sa $BACKUP_SA)" --role=roles/cloudkms.cryptoKeyEncrypter

step "Storage buckets"
# Backups: nightly/ kept 7 days, Sunday's weekly/ 29 (so 4 of them), anything else 30 (SPEC §9.5).
BACKUP_RULES='{"action":{"type":"Delete"},"condition":{"age":7,"matchesPrefix":["nightly/"]}},'\
'{"action":{"type":"Delete"},"condition":{"age":29,"matchesPrefix":["weekly/"]}},'\
'{"action":{"type":"Delete"},"condition":{"age":30}}'
for entry in "exports|{\"action\":{\"type\":\"Delete\"},\"condition\":{\"age\":7}}" "backups|$BACKUP_RULES"; do
  bucket="gs://$PROJECT_ID-${entry%%|*}"; rules="${entry#*|}"
  exists gcloud storage buckets describe "$bucket" || \
    gcloud storage buckets create "$bucket" --location="$REGION" --uniform-bucket-level-access --public-access-prevention
  printf '{"rule":[%s]}' "$rules" > "$TMP/lifecycle.json"
  gcloud storage buckets update "$bucket" --lifecycle-file="$TMP/lifecycle.json" >/dev/null
done
retry gcloud storage buckets add-iam-policy-binding "gs://$PROJECT_ID-exports" \
  --member="serviceAccount:$(sa $RUNTIME_SA)" --role=roles/storage.objectAdmin
retry gcloud storage buckets add-iam-policy-binding "gs://$PROJECT_ID-backups" \
  --member="serviceAccount:$(sa $BACKUP_SA)" --role=roles/storage.objectCreator
# Cold storage (SPEC §9.5, D68): old sealed values in packs, still encrypted with each person's
# own key. Nothing expires by age: the app removes a pack some weeks after nothing points to it.
# Autoclass moves packs nobody reads to cheaper classes, with no fee to read them back; soft delete
# keeps a removed pack 7 days.
exists gcloud storage buckets describe "gs://$PROJECT_ID-cold" || \
  gcloud storage buckets create "gs://$PROJECT_ID-cold" --location="$REGION" --uniform-bucket-level-access \
    --public-access-prevention --enable-autoclass --soft-delete-duration=7d
gcloud storage buckets update "gs://$PROJECT_ID-cold" --enable-autoclass --soft-delete-duration=7d >/dev/null
retry gcloud storage buckets add-iam-policy-binding "gs://$PROJECT_ID-cold" \
  --member="serviceAccount:$(sa $RUNTIME_SA)" --role=roles/storage.objectAdmin

step "Secrets"
for s in anthropic-api-key db-url-app db-url-migrator jwt-signing-key; do
  exists gcloud secrets describe "$s" || \
    gcloud secrets create "$s" --replication-policy=user-managed --locations="$REGION" >/dev/null
done
if [ -z "$(gcloud secrets versions list jwt-signing-key --limit=1 --format='value(name)')" ]; then
  openssl rand -base64 64 | tr -d '\n' | gcloud secrets versions add jwt-signing-key --data-file=- >/dev/null
  echo "jwt-signing-key generated (not shown)"
fi
for s in anthropic-api-key db-url-app db-url-migrator jwt-signing-key; do
  retry gcloud secrets add-iam-policy-binding "$s" --member="serviceAccount:$(sa $RUNTIME_SA)" \
    --role=roles/secretmanager.secretAccessor
done
retry gcloud secrets add-iam-policy-binding db-url-migrator --member="serviceAccount:$(sa $BACKUP_SA)" \
  --role=roles/secretmanager.secretAccessor

step "Local development credentials use this project"
gcloud auth application-default set-quota-project "$PROJECT_ID" >/dev/null 2>&1 || true

step "GitHub repository variables (not secrets)"
gh variable set GCP_PROJECT_ID   --repo "$GITHUB_REPO" --body "$PROJECT_ID"
gh variable set GCP_REGION       --repo "$GITHUB_REPO" --body "$REGION"
gh variable set GCP_WIF_PROVIDER --repo "$GITHUB_REPO" --body "projects/$PROJECT_NUMBER/locations/global/workloadIdentityPools/$POOL/providers/$PROVIDER"
gh variable set GCP_DEPLOYER_SA  --repo "$GITHUB_REPO" --body "$(sa $DEPLOYER_SA)"
gh variable set GCP_BACKUP_SA    --repo "$GITHUB_REPO" --body "$(sa $BACKUP_SA)"
gh variable set GCP_RUNTIME_SA   --repo "$GITHUB_REPO" --body "$(sa $RUNTIME_SA)"
gh variable set GCP_IMAGE_REPO   --repo "$GITHUB_REPO" --body "$REGION-docker.pkg.dev/$PROJECT_ID/$AR_REPO"
gh variable set GCP_KMS_KEY      --repo "$GITHUB_REPO" --body "projects/$PROJECT_ID/locations/$REGION/keyRings/$KEYRING/cryptoKeys/$KEY"

step "Done"
echo "Project:        $PROJECT_ID ($PROJECT_NUMBER)"
echo "Region:         $REGION"
echo "Next:           infra/neon-bootstrap.sh $PROJECT_ID, add the Claude API key, then infra/monitoring-bootstrap.sh (infra/README.md)"
