#!/usr/bin/env bash
# Points the Relentless server's investigation pokes at a new scheduled task (FR-ADM-19).
# Changes only the fire URL and token. The investigator key stays as it is, so the
# "relentless" environment's network secret needs no change.
set -euo pipefail
project=relentless-prod-4f56
read -r -p "Fire URL: " fire_url
case "$fire_url" in
  https://api.anthropic.com/v1/claude_code/routines/trig_*/fire) ;;
  *) echo "That doesn't look like a fire URL." >&2; exit 1 ;;
esac
read -r -s -p "Token (hidden): " fire_token; echo
[ -n "$fire_token" ] || { echo "No token pasted." >&2; exit 1; }
printf '%s' "$fire_url" | gcloud secrets versions add investigation-fire-url --project "$project" --data-file=- >/dev/null
printf '%s' "$fire_token" | gcloud secrets versions add investigation-fire-token --project "$project" --data-file=- >/dev/null
gcloud run services update relentless-api --project "$project" --region australia-southeast1 --quiet \
  --update-secrets="INVESTIGATION_FIRE_URL=investigation-fire-url:latest,INVESTIGATION_FIRE_TOKEN=investigation-fire-token:latest" >/dev/null
echo "Done: the new revision is serving with the new task's URL and token."
