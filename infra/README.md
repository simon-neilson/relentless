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
| Backups | Nightly, encrypted, in `gs://relentless-prod-4f56-backups/nightly/` (kept 7 days), and Sunday's in `weekly/` (kept 4 weeks) ([the nightly workflow](../.github/workflows/backup.yml)) |
| Cold storage | `gs://relentless-prod-4f56-cold` (Autoclass, 7-day soft delete): old sealed values in packs under `v1/<user id>/`, still encrypted with each person's own key, written and read by the Cloud Run service (`COLD_BUCKET`, D68). The app moves values once a day and removes a pack 35 days after nothing points to it, so a restored backup still finds its packs |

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

## Backups

[The "Nightly backup" workflow](../.github/workflows/backup.yml) runs at 16:17 UTC every night, which is 03:17 in Sydney in summer and 02:17 in winter. You can also start it by hand under Actions → Nightly backup → Run workflow. It signs in to Google Cloud as the `relentless-backup` service account, with no stored keys, and runs `infra/backup.sh`:

1. It reads the owner connection string from Secret Manager. The string is masked in the log and never printed.
2. It dumps the whole database with Postgres 18's `pg_dump`, in custom format.
3. It encrypts the dump as it streams, so nothing unencrypted is written to disk. Each backup gets its own [age](https://age-encryption.org) key pair. The dump is encrypted to the public key, and the private key is encrypted by the Cloud KMS key `field-encryption`.
4. It uploads two files to `gs://relentless-prod-4f56-backups/nightly/<UTC timestamp>/` (on Sundays, UTC, `weekly/` instead): `relentless.dump.age` and `relentless.key.enc`. It uses the Cloud Storage JSON API directly, because `gcloud storage cp` first looks up the destination object, which a create-only account may not do.

The backup account can encrypt with the KMS key but not decrypt, and can add files to the bucket but not read or delete them. So the nightly job can't read or remove older backups; reading one takes a project owner. The bucket deletes files after 30 days (SPEC §9.5).

A dump holds the schema, the data and the table grants. It doesn't hold the roles or their passwords; `infra/neon-bootstrap.sh` creates those.

### If a night fails

You hear about it two ways:

- GitHub emails you, as long as "Actions → Notify me for failed workflows only" (or all workflows) is ticked in your [notification settings](https://github.com/settings/notifications). For scheduled runs the email goes to whoever last changed the schedule in the workflow file.
- The workflow writes an `ERROR` log entry against `relentless-api`, which sets off the `relentless-api: error logged` email alert. The entry links to the failed run.

To check both reach you, start the workflow by hand with "Fail on purpose" ticked. That run makes no backup.

### Restoring

`infra/restore.sh` restores a backup into the Neon `dev` branch, never production. It uses a scratch database called `relentless_restore`, so the dev branch's own database is left alone too. Run it now and then to prove the backups work:

```bash
infra/restore.sh relentless-prod-4f56
```

That takes the newest nightly backup. To pick one, list them and pass its folder:

```bash
gcloud storage ls gs://relentless-prod-4f56-backups/nightly/ gs://relentless-prod-4f56-backups/weekly/
```

```bash
infra/restore.sh relentless-prod-4f56 nightly/2026-11-30T161702Z
```

It needs `gcloud` and `neonctl` signed in as you, Docker running, and `age` (`brew install age`). It downloads the two files, has Cloud KMS decrypt the backup's private key, and decrypts the dump as it streams into Postgres 18's `pg_restore`. Then it prints how many rows each table has and the latest migration, and drops the scratch database. Add `--keep` to leave `relentless_restore` in place so you can look around; it holds real data, so drop it afterwards with the command the script prints.

Two things it does that you might not expect:

- It skips two entries in the dump: default privileges for Neon's own `cloud_admin` role. Only Neon can set those, and every new Neon database already has them.
- It creates `relentless_app` on the dev branch if it's missing, as a role that can't log in, because the dump grants table rights to it.

This was rehearsed on 29 November 2026 with a backup of production made by `infra/backup.sh` (`rehearsal/2026-11-29T120938Z`): all 23 tables came back, up to migration `202611291058`.

Getting production itself back is a different job, and it hasn't been rehearsed. For a recent mistake, Neon's own point-in-time restore of the `main` branch is quicker than a backup. For anything older, restore with `--keep`, check the data, then load it into production by hand, with the API stopped.

## Retention sweep

After each night's backup succeeds, the same workflow runs `infra/retention-sweep.sh`. It deletes data that has outlived its retention period (SPEC §9.5), using the SQL rules in [`backend/src/main/resources/db/retention/`](../backend/src/main/resources/db/retention/README.md). That README lists what each milestone still has to add. The log shows only how many rows each rule deleted.

To see what tonight's sweep would delete, without deleting anything:

```bash
GCP_PROJECT_ID=relentless-prod-4f56 infra/retention-sweep.sh --dry-run
```

## Staging

Staging is where SVT tier 2 runs (TEST-STRATEGY §5.5, D41): a private Cloud Run service, `relentless-api-staging`, running the same image as prod, on a Neon branch with synthetic users only, simulated Claude and a local encryption phrase. It scales to zero and runs at most 2 instances, so idle it costs nothing and a run costs cents. It can't reach prod's database, keys or buckets, and it only lets in requests carrying an identity token.

Set it up once, from your Mac, signed in to `gcloud`, `neonctl` and `gh`:

```bash
infra/staging-bootstrap.sh relentless-prod-4f56
```

It creates the `staging` Neon branch schema-only (no data is copied), gives both roles new passwords there, makes an empty `relentless_staging` database that the API's migrations build, stores three staging-only secrets, creates the `relentless-staging` service account that can read only those, and sets the `GCP_STAGING_SA` variable. Nothing secret is printed, and it's safe to run again.

Then run it from GitHub: **Actions → Staging SVT → Run workflow** (on `main`). It deploys the commit's image to staging, runs a short load of synthetic users, reads Cloud Run's own latency and instance figures for the run, waits for staging to scale to zero, then times ten requests from cold (NFR-PERF-03). The results are in the run's summary.

## Merging

Pull requests merge themselves (auto-merge, squash) once the required checks pass: Secret scan, Backend, Mobile, Web and Container image. A check that's skipped because its part of the repo didn't change counts as passing.

**A pull request must be up to date with main to merge** (the "Protect main" ruleset requires the checks to have run on a branch that holds main's latest commit). So two pull requests that each pass on their own can't break main together, as two did on 5 Dec 2026. The repo is owned by a person, not an organisation, so GitHub's merge queue isn't available; instead, the [Up to date](../.github/workflows/up-to-date.yml) workflow runs whenever main moves. For every open pull request with auto-merge on, and every Dependabot one, it merges main into the branch (the "Update branch" button) and starts CI on the result, comparing with that commit of main so only the parts the pull request changes are checked. Its token can't start CI by pushing, so it starts CI by hand.

- Pull requests waiting at the same time merge one after another, each tested again on the main before it. That costs some CI time, which is free on a public repo.
- A pull request that conflicts with main isn't touched: whoever owns it merges main in and fixes it.
- After the workflow updates a branch, the session that owns it finds its next push rejected: fetch the branch, merge it, and push again.
- To run it by hand: **Actions, Up to date, Run workflow** on main.

## CI runners

The CI workflow runs where the repo variable `CI_RUNS_ON` says. It holds a JSON label or list of labels; without it, CI uses GitHub's `ubuntu-latest`. Deploy, Android APK and the nightly backup always use GitHub's runners, whatever the variable says.

The repo is public, so anyone can open a pull request, and a pull request's CI runs that pull request's own version of the workflow. On a self-hosted runner, that means code from a stranger's fork would run on the owner's Mac. Two things keep that from happening:

- **Repo setting:** Settings, Actions, General, "Approval for running fork pull request workflows from contributors" is set to require approval for all external contributors. While `CI_RUNS_ON` points at the Mac, don't approve a fork's run: point it back at GitHub's runners first.
- **No production rights on the Mac:** jobs that can deploy to Cloud Run or publish the APK never run there, so a compromised runner can't reach production.

For faster CI, point it at the self-hosted runners on the owner's Mac (two runners, both labelled `relentless-mac`, in `~/actions-runner/r1` and `r2`):

```bash
gh variable set CI_RUNS_ON --repo simon-neilson/relentless --body '["self-hosted","relentless-mac"]'
```

To go back to GitHub's runners:

```bash
gh variable delete CI_RUNS_ON --repo simon-neilson/relentless
```

On the Mac, the golden tests are skipped, because they're rendered on Linux.

### Saving minutes

The workflows only do the work a change needs. This began when the repo was private and its runners were paid for by the minute, and it still makes checks faster:

- **CI** runs Backend and Container image only when `backend/` changes. It runs Mobile only when `mobile/`, `docs/design/` or `backend/openapi.json` changes. Its debug APK build takes about 9 of Mobile's 14 minutes, so it runs only when the Android build changes: `mobile/android/` or `pubspec.yaml`/`pubspec.lock`. The secret scan always runs. A change to `ci.yml`, or a run by hand, checks everything.
- **Draft pull requests** aren't checked until they're marked ready for review.
- **Deploy** and **Android APK** don't run on `main` for changes to tests or docs alone.
- A newer push to a pull request cancels the run for the older one.

On a public repo, GitHub's standard runners cost nothing.

## Dependency updates

- **Actions are pinned** to a commit, with the version in a comment (`uses: owner/action@<sha> # v1.2.3`), so a moved tag can't change what runs. Pin any new action the same way.
- **Dependabot** ([.github/dependabot.yml](../.github/dependabot.yml)) checks the backend (Maven, Docker), the app (pub, the Android Gradle plugins), the web app (npm) and the actions every week. Each area gets one pull request for its minor and patch updates together, and one per major update. CI checks each one.
- **Minor and patch updates merge themselves** once every check on them has passed ([Dependabot merge](../.github/workflows/dependabot-merge.yml), the owner's choice of 3 Dec 2026). It reads each update's type from Dependabot's commit message, and then starts Deploy or Android APK when the update touches what they ship, since a merge made by a workflow doesn't start them. Major updates, and any update whose type isn't clear, stay open for the owner or a thread.
- **Security fixes** don't wait for the week. With Dependabot alerts and security updates on, a pull request opens as soon as an advisory affects a dependency. Both are switched on in the repo's settings: **Settings > Advanced Security**, then **Enable** beside **Dependabot alerts** and beside **Dependabot security updates**.
- **Flutter and Dart** aren't packages Dependabot can see. The [Flutter release check](../.github/workflows/flutter-release.yml) runs every Monday and opens an issue when a newer stable Flutter is out than the one CI and the APK build pin, marked "Security release" when its changelog or a Flutter or Dart advisory names a security fix. Update the `flutter-version` in `ci.yml` and `android-apk.yml` together.
