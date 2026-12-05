#!/usr/bin/env bash
#
# Turns on investigations that start themselves (SPEC FR-ADM-19, D70; docs/SETUP.md §12). Run it
# once on your Mac, signed in to gcloud as the project's owner, after adding the API trigger to the
# "Investigate problem reports" scheduled task at claude.ai/code/routines.
#
# It asks for the task's fire URL and token (the token isn't shown as you paste it), makes the
# investigator's key, keeps all three in Secret Manager, lets the API read them, and sets them on
# Cloud Run, where later deploys keep them. The key goes to your clipboard for the cloud
# environment's network secret, and is never printed.
#
# Run it again to change the task's token; it makes a new investigator key each time, so paste the
# new one into the network secret too.

set -euo pipefail

project=relentless-prod-4f56
region=australia-southeast1
service=relentless-api

read -r -p "Fire URL (https://api.anthropic.com/v1/claude_code/routines/trig_.../fire): " fire_url
case "$fire_url" in
  https://api.anthropic.com/v1/claude_code/routines/trig_*/fire) ;;
  *)
    echo "That doesn't look like a fire URL. Copy it from the task's API trigger." >&2
    exit 1
    ;;
esac
read -r -s -p "Token (hidden): " fire_token
echo
if [ -z "$fire_token" ]; then
  echo "No token pasted." >&2
  exit 1
fi
investigator_key=$(openssl rand -base64 48 | tr -d '/+=\n' | cut -c1-48)

account=$(gcloud run services describe "$service" --project "$project" --region "$region" \
  --format='value(spec.template.spec.serviceAccountName)')

put_secret() {
  local name=$1 value=$2
  if gcloud secrets describe "$name" --project "$project" >/dev/null 2>&1; then
    printf '%s' "$value" | gcloud secrets versions add "$name" --project "$project" --data-file=- >/dev/null
  else
    printf '%s' "$value" | gcloud secrets create "$name" --project "$project" \
      --replication-policy=automatic --data-file=- >/dev/null
  fi
  gcloud secrets add-iam-policy-binding "$name" --project "$project" \
    --member="serviceAccount:$account" --role=roles/secretmanager.secretAccessor >/dev/null
  echo "Saved $name"
}

put_secret investigation-fire-url "$fire_url"
put_secret investigation-fire-token "$fire_token"
put_secret investigator-key "$investigator_key"

gcloud run services update "$service" --project "$project" --region "$region" --quiet \
  --update-secrets="INVESTIGATION_FIRE_URL=investigation-fire-url:latest,INVESTIGATION_FIRE_TOKEN=investigation-fire-token:latest,INVESTIGATOR_KEY=investigator-key:latest" \
  >/dev/null
echo "Cloud Run has them; the new revision is serving."

if command -v pbcopy >/dev/null; then
  printf '%s' "$investigator_key" | pbcopy
  echo
  echo "The investigator key is on your clipboard. Paste it as the network secret (docs/SETUP.md §12, step 3)."
else
  echo "No pbcopy here: run this on your Mac, so the key goes to the clipboard and not the screen." >&2
  exit 1
fi
