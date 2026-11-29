#!/usr/bin/env bash
# Relentless: error alerts by email for the Cloud Run API (SPEC §10 Monitoring, NFR-OBS-01).
# Replaces the old n8n Error Handler workflow.
#
# Creates, in the project:
#   - an email notification channel for the address you pass
#   - "relentless-api: error logged": emails when the service writes a log entry at ERROR or
#     above. That covers app exceptions (the JSON logs carry severity and stack_trace, which
#     Error Reporting groups) and Cloud Run's own errors such as crashes or running out of
#     memory. Request logs are left out: failed requests are covered by the next policy.
#     At most one email every 5 minutes; the incident closes itself after 30 minutes.
#   - "relentless-api: 5xx responses": emails when the service returns 3 or more 5xx
#     responses within 5 minutes, including ones the app never logs (timeouts, crashes).
#
# Alerting is free until Google starts charging, no sooner than 1 September 2027. After that,
# these two policies cost about US$0.75 a month. Email and Error Reporting are free.
#
# Safe to re-run: the channel is reused, and a policy is updated in place only if it changed.
# Passing a new address adds a channel and points both policies at it; the old channel stays
# until you delete it.
# Usage: infra/monitoring-bootstrap.sh <project-id> <alert-email> [--send-test]
#   --send-test  also writes one ERROR log entry, so a real alert email reaches you
set -euo pipefail

usage="usage: monitoring-bootstrap.sh <project-id> <alert-email> [--send-test]"
PROJECT_ID="${1:?$usage}"
ALERT_EMAIL="${2:?$usage}"
SEND_TEST="${3:-}"
[ -z "$SEND_TEST" ] || [ "$SEND_TEST" = "--send-test" ] || { echo "$usage" >&2; exit 2; }
REGION="australia-southeast1"
SERVICE="relentless-api"
CHANNEL_NAME="Relentless alerts (email)"
ERROR_POLICY="$SERVICE: error logged"
FIVEXX_POLICY="$SERVICE: 5xx responses"

for tool in gcloud curl jq; do
  command -v "$tool" >/dev/null || { echo "$tool is required" >&2; exit 1; }
done

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

step() { printf '\n== %s\n' "$*"; }

# Calls the Monitoring REST API (gcloud has no GA command for notification channels).
# The access token goes to curl on stdin, so it never shows up in the process list.
monitoring_api() {
  local method="$1" path="$2" body="${3:-}"
  local args=(--silent --show-error --fail-with-body -X "$method" -H @-
    -H "x-goog-user-project: $PROJECT_ID" -H "Content-Type: application/json")
  [ -z "$body" ] || args+=(--data-binary "@$body")
  printf 'Authorization: Bearer %s\n' "$(gcloud auth print-access-token)" \
    | curl "${args[@]}" "https://monitoring.googleapis.com/v3/projects/$PROJECT_ID/$path"
}

step "APIs"
gcloud services enable monitoring.googleapis.com logging.googleapis.com clouderrorreporting.googleapis.com \
  --project="$PROJECT_ID"

step "Email notification channel"
CHANNEL="$(monitoring_api GET 'notificationChannels?pageSize=1000' \
  | jq -r --arg email "$ALERT_EMAIL" \
      '[.notificationChannels[]? | select(.type == "email" and .labels.email_address == $email)][0].name // empty')"
if [ -z "$CHANNEL" ]; then
  jq -n --arg name "$CHANNEL_NAME" --arg email "$ALERT_EMAIL" \
    '{type: "email", displayName: $name, labels: {email_address: $email}}' > "$TMP/channel.json"
  CHANNEL="$(monitoring_api POST notificationChannels "$TMP/channel.json" | jq -r .name)"
  echo "created $CHANNEL"
else
  echo "reusing $CHANNEL"
fi

# Creates the policy, or replaces the one with the same display name if it differs. Unchanged
# policies are left alone: replacing a log-based policy makes it miss entries for a few minutes.
POLICIES_CHANGED=""
apply_policy() {
  local file="$1" name existing
  name="$(jq -r .displayName "$file")"
  existing="$(gcloud monitoring policies list --project="$PROJECT_ID" --format='value(name,displayName)' \
    | awk -F'\t' -v want="$name" '$2 == want { print $1; exit }')"
  if [ -z "$existing" ]; then
    gcloud monitoring policies create --project="$PROJECT_ID" --policy-from-file="$file" --format='value(name)'
    POLICIES_CHANGED=1
  elif gcloud monitoring policies describe "$existing" --project="$PROJECT_ID" --format=json \
      | jq -e --slurpfile want "$file" \
          'del(.name, .creationRecord, .mutationRecord, .conditions[].name) == $want[0]' >/dev/null; then
    echo "unchanged $existing"
  else
    gcloud monitoring policies update "$existing" --project="$PROJECT_ID" --policy-from-file="$file" \
      --format='value(name)'
    POLICIES_CHANGED=1
  fi
}

LOGS_URL="https://console.cloud.google.com/run/detail/$REGION/$SERVICE/logs?project=$PROJECT_ID"
ERRORS_URL="https://console.cloud.google.com/errors?project=$PROJECT_ID"

step "Alert policy: $ERROR_POLICY"
jq -n --arg name "$ERROR_POLICY" --arg channel "$CHANNEL" --arg service "$SERVICE" \
  --arg logs "$LOGS_URL" --arg errors "$ERRORS_URL" '{
  displayName: $name,
  documentation: {
    subject: "Relentless: \($service) logged an error",
    mimeType: "text/markdown",
    content: "\($service) wrote a log entry at ERROR or above.\n\n- Exceptions, grouped: [Error Reporting](\($errors))\n- Full logs: [Cloud Run logs](\($logs))\n\nAt most one email every 5 minutes; the incident closes itself after 30 minutes."
  },
  combiner: "OR",
  conditions: [{
    displayName: "ERROR log entry from \($service)",
    conditionMatchedLog: {
      filter: "resource.type=\"cloud_run_revision\" AND resource.labels.service_name=\"\($service)\" AND severity>=ERROR AND NOT log_id(\"run.googleapis.com/requests\")"
    }
  }],
  alertStrategy: {notificationRateLimit: {period: "300s"}, autoClose: "1800s"},
  notificationChannels: [$channel],
  severity: "ERROR",
  enabled: true
}' > "$TMP/error-policy.json"
apply_policy "$TMP/error-policy.json"

step "Alert policy: $FIVEXX_POLICY"
jq -n --arg name "$FIVEXX_POLICY" --arg channel "$CHANNEL" --arg service "$SERVICE" \
  --arg logs "$LOGS_URL" '{
  displayName: $name,
  documentation: {
    subject: "Relentless: \($service) is returning 5xx errors",
    mimeType: "text/markdown",
    content: "\($service) returned 3 or more 5xx responses within 5 minutes. Look for crashes, timeouts or a failed start-up in the [Cloud Run logs](\($logs))."
  },
  combiner: "OR",
  conditions: [{
    displayName: "3 or more 5xx responses in 5 minutes",
    conditionThreshold: {
      filter: "resource.type=\"cloud_run_revision\" AND resource.labels.service_name=\"\($service)\" AND metric.type=\"run.googleapis.com/request_count\" AND metric.labels.response_code_class=\"5xx\"",
      aggregations: [{alignmentPeriod: "300s", perSeriesAligner: "ALIGN_SUM", crossSeriesReducer: "REDUCE_SUM"}],
      comparison: "COMPARISON_GT",
      thresholdValue: 2,
      duration: "0s",
      trigger: {count: 1}
    }
  }],
  alertStrategy: {autoClose: "1800s"},
  notificationChannels: [$channel],
  severity: "ERROR",
  enabled: true
}' > "$TMP/5xx-policy.json"
apply_policy "$TMP/5xx-policy.json"

if [ "$SEND_TEST" = "--send-test" ]; then
  step "Test alert"
  if [ -n "$POLICIES_CHANGED" ]; then
    # A new or changed log-based policy can take a few minutes to start matching.
    echo "waiting 3 minutes for the new policies to start matching"
    sleep 180
  fi
  gcloud logging write relentless-alert-test \
    '{"message":"Test alert from infra/monitoring-bootstrap.sh --send-test. No action needed."}' \
    --payload-type=json --severity=ERROR --project="$PROJECT_ID" \
    --monitored-resource-type=cloud_run_revision \
    --monitored-resource-labels="project_id=$PROJECT_ID,location=$REGION,service_name=$SERVICE,configuration_name=$SERVICE,revision_name=$SERVICE-alert-test"
  echo "wrote one ERROR log entry; the alert email should arrive within a few minutes"
fi

step "Done"
echo "Alerts for $SERVICE in $PROJECT_ID go to the channel $CHANNEL"
echo "Policies: https://console.cloud.google.com/monitoring/alerting?project=$PROJECT_ID"
