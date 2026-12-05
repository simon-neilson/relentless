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

  Settings are encrypted with the person's key (SPEC FR-KEY-01) and the rules run without it, so a period a rule reads must be one of the few kept readable: add its key to `Setting.READABLE` and to the `setting_readable_value` check, in a migration that moves its stored values from `sealed_value` to `value`.

To see what the rules would delete without deleting anything: `GCP_PROJECT_ID=relentless-prod-4f56 infra/retention-sweep.sh --dry-run`.

## What §9.5 needs, and where it stands

| Data | Period | How it's enforced |
|---|---|---|
| Audit log | 24 months | `010_audit_event.sql` |
| Backups | 7 daily and 4 weekly, none past 30 days | Bucket lifecycle rules by folder (`infra/gcp-bootstrap.sh`) |
| Export files | 7 days | Bucket lifecycle rule |
| Deleted account | Gone from backups within 30 days | Follows from the 30-day backup rule |
| Raw heart-rate samples | 30 days (a setting) | `020_hr_sample.sql`, so samples go even when a user stops syncing |
| Conversations | 12 months (a setting), then kept as the person read them, without the working behind them | The app archives a conversation's lines on the person's next request that can unlock their key (`ai/ConversationArchive`, D68), then `090_conversation_message.sql` deletes its messages |
| Block interviews | As conversations: 12 months untouched (a setting) | `050_block_interview.sql`. The blocks built from them stay |
| Usage ledger | 24 months | `030_usage_ledger.sql` |
| Usage counts | 24 months | `060_usage_day.sql` |
| Sign-in tokens | 90 days once replaced, 30 days once expired | `080_refresh_token.sql` |
| What-changed notes | 90 days after the record last changed (FR-SYNC-04) | `100_sync_change.sql`, which first records the highest number it removes, so an app that last looked before it reloads |
| Photos | Not stored; optional 30 days or forever | Nothing to delete: photos are read and discarded. Keeping them is deferred (`ai/PhotoStore`). If it lands, store 30-day photos under their own prefix (for example `photos/30d/`) so a bucket lifecycle rule removes the files, since SQL can't delete from Cloud Storage |
| Body photos | A deleted photo's image is erased 30 days after deletion (a setting), or at once with Delete for good | `040_body_photo.sql`, then `041_body_photo_analysis.sql` drops the fat and muscle analyses of erased photos; Delete for good and withdrawing the `body_photos` consent erase both in the app. The original photo is never stored |
| Something's off screenshots | 30 days after the note was sent; the note and its words stay until the account goes | `070_feedback_note_screenshot.sql`. The console stops showing one at 30 days even if a night is missed (`admin_notes`, `admin_note_screenshot`) |
| Drafts | Not in §9.5 | The spec sets no period for unreviewed drafts. If one is agreed, add a `draft` rule |
| Export download link | Valid for 24 hours | The export is returned directly as JSON (`ExportService`), so there's no link yet. When it becomes a file in Cloud Storage, sign its link for 24 hours |
