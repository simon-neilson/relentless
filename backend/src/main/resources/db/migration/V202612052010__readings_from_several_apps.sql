-- Readings of one type from different apps within 30 minutes are the same reading, and the latest
-- wins (SPEC FR-DEV-06, D74). The server decides, across syncs and hubs, so each reading's value is
-- kept on its record: a reading that loses is 'outranked' and points at the entry of the one that
-- won, and counts again if that one is deleted at its source. Values are sealed like every health
-- value (FR-KEY-01).
alter table external_ref drop constraint external_ref_link_check;
alter table external_ref
    add constraint external_ref_link_check check (link in ('own', 'merged', 'attached', 'outranked'));

alter table external_ref add column reading_value bytea;
alter table external_ref add column reading_value2 bytea;
