-- Milestones on the way to a long goal (SPEC FR-GOAL-18 to FR-GOAL-23, D54). A goal's plan is
-- where its milestones start from; each milestone is a figure to be at by a date, and the goal's
-- own target is always the last, so it isn't stored here. Whether a milestone is reached or passed
-- by is worked out from the data, never stored (FR-GOAL-19).

create table goal_plan (
    target_id   uuid primary key references derived_target (id) on delete cascade,
    user_id     uuid           not null references app_user (id) on delete cascade,
    -- The goal's figure on the day the plan was made, which the line runs from.
    start_value numeric(14, 4) not null,
    start_on    date           not null,
    created_at  timestamptz    not null default now(),
    updated_at  timestamptz    not null default now()
);

alter table goal_plan enable row level security;
create policy goal_plan_own_rows on goal_plan
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on goal_plan to ${app_role};

create table goal_milestone (
    id         uuid primary key,
    user_id    uuid           not null references app_user (id) on delete cascade,
    target_id  uuid           not null references goal_plan (target_id) on delete cascade,
    -- Its place in date order, from 1.
    position   integer        not null check (position > 0),
    value      numeric(14, 4) not null,
    due_on     date           not null,
    -- It can only be reached after the day it was planned.
    planned_on date           not null,
    created_at timestamptz    not null default now(),
    updated_at timestamptz    not null default now(),
    unique (target_id, position)
);

create index goal_milestone_user on goal_milestone (user_id);

alter table goal_milestone enable row level security;
create policy goal_milestone_own_rows on goal_milestone
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on goal_milestone to ${app_role};

-- Each version of a goal keeps a copy of its plan and milestones as they stood (FR-GOAL-02):
-- {"start": {"value": 104.2, "on": "2026-12-03"}, "milestones": [{"value": 102.5, "due": "2027-01-01"}]}.
-- Null for a version without milestones.
alter table derived_target_version add column milestones jsonb;
