-- Record versions (SPEC §8.10, FR-SYNC-05): every change to a row raises its version, whatever the
-- change wrote. V202612060430__entry_versions.sql attaches it to food_entry, activity_entry and
-- measurement.
--
-- A repeatable migration: Flyway runs it again whenever this file changes, after every versioned
-- migration. See "Database functions" in backend/README.md.

create or replace function bump_version() returns trigger
    language plpgsql
as
$$
begin
    new.version := old.version + 1;
    return new;
end
$$;
