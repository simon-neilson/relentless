-- The starter exercise library (FR-TRN-02). An exercise added from it, or matched to it, keeps the
-- starter exercise's key, so the library knows which starter exercises you already have.
alter table exercise add column catalog_key text check (catalog_key ~ '^[a-z][a-z0-9_]{0,59}$');

create unique index exercise_catalog_key_in_use on exercise (user_id, catalog_key)
    where catalog_key is not null and archived_at is null;
