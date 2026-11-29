# Infrastructure

These scripts set up the budget hosting described in [SPEC §10](../docs/SPEC.md). Run them once, in this order. Both are safe to re-run.

| Step | Command | What it does |
|---|---|---|
| 1 | `infra/gcp-bootstrap.sh <project-id> <billing-account-id>` | Google Cloud setup in Sydney. Creates the project, budget alerts, container registry, service accounts, keyless deploys from GitHub (main branch only), the KMS key, storage buckets and the secrets, then sets the GitHub repo variables. |
| 2 | `infra/neon-bootstrap.sh <project-id>` | Neon Postgres in Sydney. Creates the project and database, the owner and restricted app roles, and a `dev` branch, then puts both connection strings straight into Secret Manager. |
| 3 | You add the Claude API key (below) | The only secret you handle yourself |

## Current environment

| | |
|---|---|
| Google Cloud project | `relentless-prod-4f56`, region `australia-southeast1` |
| Neon project | `curly-firefly-30416649` (`relentless`), region `aws-ap-southeast-2`, Postgres 18 |
| Database roles | `relentless_owner` (migrations and backups), `relentless_app` (app, restricted to the `app` schema) |

## Adding the Claude API key

Run this in your own Terminal app, then paste the key at the hidden prompt and press Enter:

```bash
read -s "KEY?Paste your Claude API key: " && printf '%s' "$KEY" | gcloud secrets versions add anthropic-api-key --project=relentless-prod-4f56 --data-file=- && unset KEY
```

It goes straight to Secret Manager. Nothing is shown on screen or saved in your shell history.

## What it costs

On the budget setup, expect about A$0–5 a month for Google Cloud and nothing for Neon's free tier. The budget emails your billing account's admins at A$10, A$18 and A$20, and when spend is forecast to pass A$20.

## Still to add

The Cloud Run service and the error-alert policy are created when the API is first deployed by the GitHub Actions workflow (M2).
