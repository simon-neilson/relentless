-- Backfilled estimates (FR-BACK-08): entries worked out from the weight change across a gap carry
-- their own source, and the change that saves them its own origin.
alter table food_entry drop constraint food_entry_source_check;
alter table food_entry add constraint food_entry_source_check
    check (source in ('CHAT', 'PHOTO', 'FORM', 'IMPORT', 'BACKFILL', 'ESTIMATE', 'HEALTH_CONNECT', 'WORKOUT'));

alter table activity_entry drop constraint activity_entry_source_check;
alter table activity_entry add constraint activity_entry_source_check
    check (source in ('CHAT', 'PHOTO', 'FORM', 'IMPORT', 'BACKFILL', 'ESTIMATE', 'HEALTH_CONNECT', 'WORKOUT'));

alter table measurement drop constraint measurement_source_check;
alter table measurement add constraint measurement_source_check
    check (source in ('CHAT', 'PHOTO', 'FORM', 'IMPORT', 'BACKFILL', 'ESTIMATE', 'HEALTH_CONNECT', 'WORKOUT'));

alter table changeset drop constraint changeset_origin_check;
alter table changeset add constraint changeset_origin_check
    check (origin in ('CHAT', 'FORM', 'PHOTO', 'IMPORT', 'BACKFILL', 'ESTIMATE', 'SYNC', 'COACH', 'WORKOUT', 'UNDO',
                      'REVERT'));
