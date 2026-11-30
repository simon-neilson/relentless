-- Gym sessions deleted from the Log (their activity entry deleted), kept so that restoring the
-- entry or undoing the delete brings the session back with its exercises and sets (FR-HIST-02).
-- Rows are as the tables stored them (to_jsonb); records are worked out again on restore.

create table workout_session_removed (
    session_id        uuid primary key,
    user_id           uuid        not null references app_user (id) on delete cascade,
    activity_entry_id uuid        not null,
    session           jsonb       not null,
    exercises         jsonb       not null,
    sets              jsonb       not null,
    removed_at        timestamptz not null default now(),
    created_at        timestamptz not null default now(),
    updated_at        timestamptz not null default now()
);

create index workout_session_removed_entry on workout_session_removed (user_id, activity_entry_id);

alter table workout_session_removed enable row level security;
create policy workout_session_removed_own_rows on workout_session_removed
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, delete on workout_session_removed to ${app_role};
