# Data breach response plan

What to do if personal information held by Relentless may have been accessed, disclosed or lost without permission (SPEC §9.7). It follows the Notifiable Data Breaches (NDB) scheme under the Privacy Act 1988. Health information is sensitive information, so treat any suspected breach of it as serious until the assessment says otherwise.

The owner runs every step. Keep a dated record from the first minute (step 5); it's needed whatever the outcome.

## 1. Detect

Signs that start this plan:

- An alert email: "relentless-api: error logged" or "relentless-api: 5xx responses" (`infra/monitoring-bootstrap.sh`) with a cause you can't explain, or a failed nightly backup alert.
- A gitleaks finding in CI, a GitHub secret-scanning alert, or a secret seen anywhere it shouldn't be: a log, a chat, a commit, a screenshot.
- `AUTH_REFRESH_TOKEN_REUSED` or a burst of `AUTH_LOGIN_FAILED` in the audit log (`app.audit_event`).
- Unexpected activity in Google Cloud (IAM changes, new service account keys, Secret Manager reads), in Neon (new roles, branches or connections), or on GitHub (new deploy keys, workflow changes, runs nobody started).
- A lost or stolen phone that was signed in.
- A report from a user, Anthropic, Google, Neon or GitHub.

## 2. Contain

Do what fits what's known, most urgent first. Each step can be undone later; speed matters more than precision here.

| If this may be exposed | Do this |
|---|---|
| A phone, or a user's tokens | Revoke that user's sessions: `update app.refresh_token set revoked_at = now() where user_id = '<id>' and revoked_at is null;` as the owner. Access tokens stop working at once (the session check), not just at expiry. |
| The JWT signing key | Add a new `jwt-signing-key` version (`openssl rand -base64 64`) and redeploy. Every session ends and everyone signs in again. |
| A database password or connection string | Reset the role's password in Neon, run `infra/neon-bootstrap.sh` to write fresh connection strings to Secret Manager, and redeploy. |
| The Anthropic API key | Revoke it in the Anthropic Console, add a new `anthropic-api-key` version, and redeploy. |
| The GitHub repo or its workflows | Disable Actions on the repo, remove any self-hosted runners (Settings, Actions, Runners) and review recent workflow runs and commits on `main`. |
| Google Cloud access | Disable the affected service account, and check its IAM bindings and recent audit logs. |
| The whole service | Take the API off the internet until it's understood: `gcloud run services remove-iam-policy-binding relentless-api --region=<region> --member=allUsers --role=roles/run.invoker`. Adding the binding back restores it. |

Sensitive health fields are encrypted with per-user keys wrapped by Cloud KMS. A copy of the database or of a backup without KMS access doesn't expose them. Disable the KMS key version only if KMS access itself may be compromised: it makes those fields unreadable to the app too.

Keep evidence. Don't delete logs, branches or audit rows while containing.

## 3. Assess

The NDB scheme gives 30 days to assess a suspected breach. Aim for days. Answer:

- What data, whose, and how much? Which classes (SPEC §9.2): account, sensitive health, general health, media, operational?
- Was it accessed or disclosed, or only at risk? Was sensitive health data readable, or only its ciphertext?
- Is serious harm likely, for example to health, reputation, finances or safety? Has containment already removed that likelihood (the NDB "remedial action" exception)?

It's an eligible data breach if unauthorised access or disclosure happened (or loss made it likely), serious harm is likely, and remedial action hasn't prevented that.

## 4. Notify

If it's an eligible data breach, as soon as practicable:

1. Prepare the statement the OAIC asks for: who we are and how to contact us, what happened, the kinds of information involved, and what affected people should do.
2. Lodge it with the OAIC through its online Notifiable Data Breach form (oaic.gov.au).
3. Tell each affected person directly, by email, with the same content. If that isn't practicable, publish it where they'll see it.

Tell Anthropic, Google or Neon too if their systems were involved. Get legal advice before notifying if others besides the owner use the app (SPEC §1.4, R3).

## 5. Record and review

For every suspected breach, notifiable or not, keep a record outside this public repo: when it was found, what happened, what was contained and when, the assessment and its reasoning, and who was told. Then:

- Fix the cause and add a test or check that would have caught it.
- Update this plan if a step was missing or wrong.
- Review whether secrets, keys or access should be rotated anyway.
