-- Undoing a merge (FR-TRN-02, D61): what a merge moved, so it can be put back, and the likely
-- duplicates someone has said are not the same.

create table exercise_merge (
    id                uuid primary key,
    user_id           uuid        not null references app_user (id) on delete cascade,
    from_exercise_id  uuid        not null references exercise (id) on delete cascade,
    into_exercise_id  uuid        not null references exercise (id) on delete cascade,
    merged_at         timestamptz not null,
    undone_at         timestamptz,
    created_at        timestamptz not null default now(),
    updated_at        timestamptz not null default now()
);

create index exercise_merge_user on exercise_merge (user_id);

alter table exercise_merge enable row level security;
create policy exercise_merge_own_rows on exercise_merge
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on exercise_merge to ${app_role};

-- One row per template entry, session entry or set the merge moved.
create table exercise_merge_item (
    id          uuid primary key,
    user_id     uuid        not null references app_user (id) on delete cascade,
    merge_id    uuid        not null references exercise_merge (id) on delete cascade,
    kind        text        not null check (kind in ('TEMPLATE', 'WORKOUT', 'SET')),
    item_id     uuid        not null,
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now()
);

create index exercise_merge_item_merge on exercise_merge_item (merge_id);

alter table exercise_merge_item enable row level security;
create policy exercise_merge_item_own_rows on exercise_merge_item
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on exercise_merge_item to ${app_role};

-- A group of likely duplicates marked "Not the same": the exercise ids in the group, sorted and
-- joined, so the same group isn't pointed out again.
create table exercise_duplicate_dismissal (
    id          uuid primary key,
    user_id     uuid        not null references app_user (id) on delete cascade,
    group_key   text        not null check (length(group_key) between 36 and 2000),
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now(),
    unique (user_id, group_key)
);

alter table exercise_duplicate_dismissal enable row level security;
create policy exercise_duplicate_dismissal_own_rows on exercise_duplicate_dismissal
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on exercise_duplicate_dismissal to ${app_role};
