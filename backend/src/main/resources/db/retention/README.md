# Retention rules

Each `.sql` file here deletes one kind of data once it has outlived its retention period (SPEC §9.5). `infra/retention-sweep.sh` runs them nightly, in name order, from the "Nightly backup" workflow, after that night's backup has succeeded.

They are plain SQL, not app code, because they reach across users. Row-level security stops the app's own role from doing that, so the sweep connects as the database owner, the same way Flyway does.

## Adding a rule

Add `NNN_<table>.sql` in the package's own pull request, with the table's migration. `RetentionSweepIntegrationTest` runs every file against the migrated schema, so a rule that no longer matches the schema fails CI.

- `delete` or `update` statements only, each ending in `;`. No `returning`, no `select` on its own and no psql commands: the job's log must show row counts and nothing else.
- Write `app.` in front of table names. The owner's search path doesn't include the schema.
- Safe to run twice, and safe to miss a night.
- A period the user can change is read from `app.setting`, falling back to the default in `settings/defaults.yml`:

```sql
delete from app.hr_sample s
where s.at < now() - make_interval(days => coalesce(
    (select (value #>> '{}')::int from app.setting
     where user_id = s.user_id and key = 'sync.hrRawRetentionDays'), 30));
```

To see what the rules would delete without deleting anything: `GCP_PROJECT_ID=relentless-prod-4f56 infra/retention-sweep.sh --dry-run`.

## What §9.5 needs, and where it stands

| Data | Period | How it's enforced |
|---|---|---|
| Audit log | 24 months | `010_audit_event.sql` |
| Backups | 30 days | Bucket lifecycle rule (`infra/gcp-bootstrap.sh`) |
| Export files | 7 days | Bucket lifecycle rule |
| Deleted account | Gone from backups within 30 days | Follows from the 30-day backup rule |
| Raw heart-rate samples | 30 days (a setting) | INTEGRATION(M5): `hr_sample` is swept on each sync, so samples outlive the period if a user stops syncing. Add a rule like the example above. |
| Conversations | 12 months, then summarised and deleted (a setting) | INTEGRATION(M8): the summary needs Claude, so the backend writes it; add a rule that deletes messages of conversations past the period once they're summarised. |
| Usage ledger | 24 months | INTEGRATION(M8): add `usage_ledger` rule when the table lands. |
| Photos | Not stored; optional 30 days or forever | INTEGRATION(M4): when `photo` exists, add a rule deleting rows past `expires_at`. Store 30-day photos under their own prefix (for example `photos/30d/`) so a bucket lifecycle rule removes the files; SQL can't delete from Cloud Storage. |
| Drafts | Not in §9.5 | INTEGRATION(M4): the spec sets no period for unreviewed drafts. If one is agreed, add a `draft` rule. |
| Export download link | Valid for 24 hours | INTEGRATION(export archive): the export is still returned directly as JSON (`ExportService`). When it becomes a file in Cloud Storage, sign its link for 24 hours. |
