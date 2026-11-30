-- Each time an earlier AI estimate is reused instead of asking the AI again, where the reuse isn't
-- already counted on a usage_ledger row: today, a session burn scaled from an earlier session's
-- (FR-TRN-14, D14). The usage screen counts these as cache hits (FR-AI-05).
create table estimate_reuse (
    id         uuid primary key,
    user_id    uuid        not null references app_user (id) on delete cascade,
    -- The AI task whose call was saved, such as session_burn.
    task       text        not null check (length(task) between 1 and 60),
    at         timestamptz not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create index estimate_reuse_user_at on estimate_reuse (user_id, at);

alter table estimate_reuse enable row level security;
create policy estimate_reuse_own_rows on estimate_reuse
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

-- Kept as written, like the usage ledger.
grant select, insert on estimate_reuse to ${app_role};

-- Burns already scaled before this table existed, dated when their session last changed.
insert into estimate_reuse (id, user_id, task, at)
select gen_random_uuid(), user_id, 'session_burn', updated_at
from workout_session
where coach_kcal_from is not null;
