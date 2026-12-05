-- Versions on logged entries (SPEC §8.10, FR-SYNC-02, FR-SYNC-05): food, activity and measurement
-- entries can be changed from the phone and the web, so each carries a version that every change
-- raises, and a change made from an older copy is refused with 409 CHANGED_ELSEWHERE rather than
-- written over the newer one.
--
-- The database raises it, not the app: background writers (health sync, the coach, Undo) change
-- entries too, and they shouldn't fail on a version they never read. Undo's restored copy can't
-- wind it back either. R__record_version_functions.sql holds the function's current definition;
-- it's created here as well because the triggers need it straight away.
alter table food_entry
    add column version bigint not null default 0;
alter table activity_entry
    add column version bigint not null default 0;
alter table measurement
    add column version bigint not null default 0;

create function bump_version() returns trigger
    language plpgsql
as
$$
begin
    new.version := old.version + 1;
    return new;
end
$$;

create trigger food_entry_version
    before update on food_entry
    for each row execute function bump_version();
create trigger activity_entry_version
    before update on activity_entry
    for each row execute function bump_version();
create trigger measurement_version
    before update on measurement
    for each row execute function bump_version();
