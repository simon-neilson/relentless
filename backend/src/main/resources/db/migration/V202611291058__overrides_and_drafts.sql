-- Overrides of automatic entries (FR-HIST-04) and drafts awaiting review (SPEC §3, FR-BACK-03,
-- FR-BACK-06, FR-FOOD-04).

-- A manual value that replaces, tops up or excludes a device value. Syncing never touches these.
-- Soft-deleted, so removing one can be undone; removing it brings the device value back.
create table override (
    id              uuid primary key,
    user_id         uuid        not null references app_user (id) on delete cascade,
    date            date        not null,
    -- steps, active_kcal, or measurement for one reading (with target_entry_id).
    metric          text        not null check (metric in ('STEPS', 'ACTIVE_KCAL', 'MEASUREMENT')),
    mode            text        not null check (mode in ('REPLACE', 'ADD', 'EXCLUDE')),
    value           numeric(10, 2),
    reason          text        not null check (length(reason) between 1 and 300),
    -- The entry an EXCLUDE applies to, such as one blood-pressure reading.
    target_entry_id uuid,
    deleted_at      timestamptz,
    created_at      timestamptz not null default now(),
    updated_at      timestamptz not null default now(),
    check ((mode = 'EXCLUDE') = (value is null)),
    check (metric <> 'MEASUREMENT' or (mode = 'EXCLUDE' and target_entry_id is not null))
);
create index override_user_date_idx on override (user_id, date);

-- Proposed entries not yet saved: from a back-fill, an import or a photo. Reviewed day by day,
-- then committed as one changeset.
create table draft (
    id              uuid primary key,
    user_id         uuid        not null references app_user (id) on delete cascade,
    origin          text        not null check (origin in ('BACKFILL', 'IMPORT', 'PHOTO')),
    status          text        not null check (status in ('OPEN', 'COMMITTED', 'DISCARDED')),
    title           text        not null check (length(title) between 1 and 200),
    conversation_id uuid,
    import_job_id   uuid,
    -- Proposals that come with the draft, such as an Events context entry (FR-BACK-05).
    proposals       jsonb       not null default '[]',
    created_at      timestamptz not null default now(),
    updated_at      timestamptz not null default now()
);
create index draft_user_status_idx on draft (user_id, status);

create table draft_item (
    id          uuid primary key,
    user_id     uuid        not null references app_user (id) on delete cascade,
    draft_id    uuid        not null references draft (id) on delete cascade,
    position    integer     not null check (position >= 0),
    occurred_on date        not null,
    -- The entry as it would be logged (EntriesApi.EntryInput).
    entry       jsonb       not null,
    status      text        not null check (status in ('INCLUDED', 'EXCLUDED', 'COMMITTED')),
    -- Where it came from in an import (a row or passage), so re-running an import finds it.
    source_ref  text check (length(source_ref) <= 200),
    note        text check (length(note) <= 500),
    committed_entry_id uuid,
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now()
);
create index draft_item_draft_idx on draft_item (draft_id, occurred_on, position);

alter table override enable row level security;
create policy override_own_rows on override
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table draft enable row level security;
create policy draft_own_rows on draft
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table draft_item enable row level security;
create policy draft_item_own_rows on draft_item
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update on override to ${app_role};
grant select, insert, update, delete on draft to ${app_role};
grant select, insert, update, delete on draft_item to ${app_role};
