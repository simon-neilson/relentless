-- How much each person uses each of the app's functions, per day (SPEC FR-ADM-05, D47). A count of
-- requests, and nothing else: not what was sent, and not when in the day. The day is the person's
-- own, ending when they say their day ends (§5.1).

create table usage_day (
    user_id    uuid        not null references app_user (id) on delete cascade,
    day        date        not null,
    -- The function, from usage/functions.yml (FR-ADM-04).
    function   text        not null check (function ~ '^[a-z][a-z0-9_]{0,39}$'),
    client     text        not null check (client in ('android', 'ios', 'web', 'other')),
    -- Whether the person made the requests themselves; a background sync didn't.
    active     boolean     not null,
    requests   integer     not null check (requests > 0),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    primary key (user_id, day, function, client, active)
);

alter table usage_day enable row level security;
create policy usage_day_own_rows on usage_day
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

revoke all on usage_day from ${app_role};
grant select, insert, update on usage_day to ${app_role};
