-- A paused goal (SPEC FR-GOAL-22, D54): not judged while paused, and its dates hold. Resuming
-- deletes the row, and can move the goal's date and open milestones back by the time paused.

create table goal_pause (
    target_id  uuid primary key references derived_target (id) on delete cascade,
    user_id    uuid        not null references app_user (id) on delete cascade,
    paused_on  date        not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

alter table goal_pause enable row level security;
create policy goal_pause_own_rows on goal_pause
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on goal_pause to ${app_role};
