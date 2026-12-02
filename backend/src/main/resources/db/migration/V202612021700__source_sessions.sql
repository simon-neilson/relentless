-- Sessions from connected sources (SPEC §4.21, FR-SRC-03, FR-SRC-04). An entry a source brought in
-- has its own source, and the change that saves it its own origin, so a source's sessions are never
-- taken for a device's figures. Dedupe keys can name any source in the registry, not only
-- Health Connect.
alter table food_entry drop constraint food_entry_source_check;
alter table food_entry add constraint food_entry_source_check
    check (source in ('CHAT', 'PHOTO', 'FORM', 'IMPORT', 'BACKFILL', 'ESTIMATE', 'HEALTH_CONNECT', 'WORKOUT',
                      'SOURCE'));

alter table activity_entry drop constraint activity_entry_source_check;
alter table activity_entry add constraint activity_entry_source_check
    check (source in ('CHAT', 'PHOTO', 'FORM', 'IMPORT', 'BACKFILL', 'ESTIMATE', 'HEALTH_CONNECT', 'WORKOUT',
                      'SOURCE'));

alter table measurement drop constraint measurement_source_check;
alter table measurement add constraint measurement_source_check
    check (source in ('CHAT', 'PHOTO', 'FORM', 'IMPORT', 'BACKFILL', 'ESTIMATE', 'HEALTH_CONNECT', 'WORKOUT',
                      'SOURCE'));

alter table changeset drop constraint changeset_origin_check;
alter table changeset add constraint changeset_origin_check
    check (origin in ('CHAT', 'FORM', 'PHOTO', 'IMPORT', 'BACKFILL', 'ESTIMATE', 'SYNC', 'COACH', 'WORKOUT', 'UNDO',
                      'REVERT', 'SOURCE'));

alter table external_ref drop constraint external_ref_source_check;
alter table external_ref add constraint external_ref_source_check
    check (source ~ '^[a-z][a-z0-9_]{0,39}$');
