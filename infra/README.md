# Infrastructure

These scripts set up the budget hosting described in [SPEC §10](../docs/SPEC.md). Run them once, in this order. All of them are safe to re-run.

| Step | Command | What it does |
|---|---|---|
| 1 | `infra/gcp-bootstrap.sh <project-id> <billing-account-id>` | Google Cloud setup in Sydney. Creates the project, budget alerts, container registry, service accounts, keyless deploys from GitHub (main branch only), the KMS key, storage buckets and the secrets, then sets the GitHub repo variables. |
| 2 | `infra/neon-bootstrap.sh <project-id>` | Neon Postgres in Sydney. Creates the project and database, the owner and restricted app roles, and a `dev` branch, then puts both connection strings straight into Secret Manager. |
| 3 | You add the Claude API key (below) | The only secret you handle yourself |
| 4 | `infra/monitoring-bootstrap.sh <project-id> <alert-email> [--send-test]` | Error alerts by email for the API (below). Creates the email channel and two alert policies. `--send-test` also sends you one test alert. |

## Current environment

| | |
|---|---|
| Google Cloud project | `relentless-prod-4f56`, region `australia-southeast1` |
| Neon project | `curly-firefly-30416649` (`relentless`), region `aws-ap-southeast-2`, Postgres 18 |
| Database roles | `relentless_owner` (migrations and backups), `relentless_app` (app, restricted to the `app` schema) |
| Cloud Run service | `relentless-api`, created and updated by [the deploy workflow](../.github/workflows/deploy.yml) on every merge to `main` |
| Error alerts | Email channel `Relentless alerts (email)`, policies `relentless-api: error logged` and `relentless-api: 5xx responses` |

## Adding the Claude API key

Run this in your own Terminal app, then paste the key at the hidden prompt and press Enter:

```bash
read -s "KEY?Paste your Claude API key: " && printf '%s' "$KEY" | gcloud secrets versions add anthropic-api-key --project=relentless-prod-4f56 --data-file=- && unset KEY
```

It goes straight to Secret Manager. Nothing is shown on screen or saved in your shell history.

## What it costs

On the budget setup, expect about A$0–5 a month for Google Cloud and nothing for Neon's free tier. The budget emails your billing account's admins at A$10, A$18 and A$20, and when spend is forecast to pass A$20.

Error Reporting and email alerts are free. Cloud Monitoring starts charging for alert policies no sooner than 1 September 2027: US$0.35 a month per condition, plus US$0.50 per million points a metric condition reads. For the two policies here, that's about US$0.75 a month. The log-based policy reads no points. Logs are free up to 50 GiB a project each month and kept for 30 days.

## Error alerts

These replace the n8n Error Handler workflow. `infra/monitoring-bootstrap.sh` sets them up for `relentless-api`:

| Policy | Emails you when | Notes |
|---|---|---|
| `relentless-api: error logged` | The service writes a log entry at `ERROR` or above | Catches app exceptions and Cloud Run's own errors, such as a crash or running out of memory. Request logs are left out, because the 5xx policy covers failed requests. At most one email every 5 minutes. |
| `relentless-api: 5xx responses` | The service returns 3 or more 5xx responses within 5 minutes | Catches failures the app never logs, such as timeouts or a failed start-up |

Incidents close themselves after 30 minutes. The app logs JSON with `severity` and `stack_trace`, so [Error Reporting](https://console.cloud.google.com/errors?project=relentless-prod-4f56) groups the exceptions behind an alert. Each email links there and to the service's logs.

To set up the alerts, or to change the address, run:

```bash
infra/monitoring-bootstrap.sh relentless-prod-4f56 you@example.com --send-test
```

Use your own address. It's passed to the script, never saved in the repo. `--send-test` writes one `ERROR` log entry for the service, so a real alert email should reach you within a few minutes. If you change the address, both policies move to the new channel. The old channel stays until you delete it under Monitoring → Alerting → Edit notification channels.
