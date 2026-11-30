-- Goals (SPEC §4.18): confirmed derived targets drive Today, Trends and the coach's reports. A habit
-- goal is a target whose metric starts habit. (habit.stretch); its figure is the days ticked.

-- The user's priority order (FR-GOAL-02): lower comes first; null goes after, oldest first.
alter table derived_target add column priority integer check (priority is null or priority >= 0);
-- Whether the goal shows on Today (FR-GOAL-05). Hidden goals are still tracked.
alter table derived_target add column show_on_today boolean not null default true;

-- A habit goal ticked for a day (FR-GOAL-07). Unticking deletes the row.
create table habit_tick (
    id          uuid primary key,
    user_id     uuid        not null references app_user (id) on delete cascade,
    target_id   uuid        not null references derived_target (id) on delete cascade,
    occurred_on date        not null,
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now(),
    unique (target_id, occurred_on)
);

create index habit_tick_user_day on habit_tick (user_id, occurred_on);

alter table habit_tick enable row level security;
create policy habit_tick_own_rows on habit_tick
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on habit_tick to ${app_role};

-- Which of Today's standard cards show, in what order (FR-GOAL-06): a JSON array of
-- {"key": "energy", "shown": true}. No row means the defaults.
create table today_layout (
    user_id    uuid primary key references app_user (id) on delete cascade,
    cards      jsonb       not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

alter table today_layout enable row level security;
create policy today_layout_own_rows on today_layout
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on today_layout to ${app_role};
