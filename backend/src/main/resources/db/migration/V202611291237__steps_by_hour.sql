-- Steps hour by hour (SPEC §4.14, FR-DEV-02: "daily total plus hourly"). The day's total is the
-- device activity entry; activity entries have no place for the hours, so they're kept here, one row
-- a day, from Health Connect's hourly totals.
create table steps_by_hour (
    id         uuid primary key,
    user_id    uuid        not null references app_user (id) on delete cascade,
    date       date        not null,
    -- 24 totals from local midnight: [0, 0, ..., 812, 1450, ...]
    hours      jsonb       not null check (jsonb_typeof(hours) = 'array' and jsonb_array_length(hours) = 24),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    unique (user_id, date)
);

alter table steps_by_hour enable row level security;
create policy steps_by_hour_own_rows on steps_by_hour
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on steps_by_hour to ${app_role};
