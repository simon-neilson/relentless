# ADR 0001: M4 logging data model and AI core choices

- Status: accepted (proposed with the M4 Logging pull requests, for the owner to confirm)
- Date: 29 November 2026
- Spec: §6, §8.4, FR-MEAS-01, FR-MEAS-05, FR-HIST-01 to FR-HIST-04, FR-FOOD-04, FR-AI-01

## Context

Building M4 raised a few points where the spec's data model or AI design left a choice open, or where following it to the letter would have made something harder. Each choice below is small and can be reversed.

## Decisions

1. **Each user has their own copy of the measurement types.** §8.4 suggests shared system rows (`user_id` null). The seeded types live in `logging/measurement-types.yml`, and each user gets a copy on first use. Definitions are theirs to confirm and edit, and every edit is versioned (FR-MEAS-04, FR-MEAS-05). Per-user rows make that simple and keep row-level security the same on every table.
2. **Only `open` and `closed` are stored on `day`.** `unlogged`, `reconstructed` and "closed on its own after the cut-off hour" are worked out from the day's entries, so reading a day never writes.
3. **Changesets hold each entry's stored state.** `entity_revision.before` and `after` are the row as stored, so encrypted values (blood pressure) stay encrypted in the history. Undo and revert work through one `RevisionStore` per entity type, so other features can join the history.
4. **Overrides are their own rows.** They're never folded into device entries, so a re-sync can't touch them, and removing one brings the device value back (FR-HIST-04). The effective value is worked out when it's read.
5. **Photos are never stored.** They're re-encoded without metadata, held in memory for 30 minutes, and the stored conversation keeps a placeholder. Photo retention (`photos.retention`) needs Cloud Storage and is left for later.
6. **A task's settings are stored per user as overrides of `ai/tasks.yml`.** They aren't settings in `settings/defaults.yml`, because the valid models come from the model catalogue (FR-AI-04), so adding a model needs no settings change. Context scope stays with each section's task list (FR-CTX-05), unless a task's settings name section types.
7. **The assistant logs directly, with Undo; back-fills, imports and photos go through drafts.** A typed log is one changeset, shown with Undo straight away (FR-FOOD-06). Multi-day and multi-item proposals from Claude are reviewed day by day first (§6.6).
8. **Saving an estimate confirms it for the cache.** The person sees each logged estimate with Undo, so logging it is taken as confirming it (FR-FOOD-09).

## Consequences

- The `measurement_type` row in §8.4 now reads "one row per user, copied from the seeded types".
- Removing a seeded type from the YAML file doesn't remove users' copies; that needs a migration.
