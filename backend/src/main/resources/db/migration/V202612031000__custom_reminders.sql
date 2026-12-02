-- Reminders of your own (FR-NOT-03) and quiet hours (FR-NOT-04). The phone schedules them itself,
-- so a time is minutes after midnight on the phone's clock. Days are a bit mask of ISO weekdays:
-- Monday is 1, Tuesday 2, Wednesday 4 and so on to Sunday, 64.

create table custom_reminder (
    id            uuid primary key,
    user_id       uuid        not null references app_user (id) on delete cascade,
    name          text        not null check (length(name) between 1 and 60),
    days          smallint    not null check (days between 1 and 127),
    minute_of_day integer     not null check (minute_of_day between 0 and 1439),
    -- What tapping it opens: a habit goal ready to tick, a goal on Today or a session in Train.
    tie_kind      text check (tie_kind in ('HABIT', 'GOAL', 'SESSION')),
    tie_id        uuid,
    position      integer     not null default 0,
    created_at    timestamptz not null default now(),
    updated_at    timestamptz not null default now(),
    check ((tie_kind is null) = (tie_id is null))
);

create index custom_reminder_user on custom_reminder (user_id, position);

alter table custom_reminder enable row level security;
create policy custom_reminder_own_rows on custom_reminder
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on custom_reminder to ${app_role};

-- A period when no reminder arrives. It starts on each of its days at start_minute and ends at
-- end_minute, the next day when end_minute is earlier (overnight).
create table quiet_period (
    id           uuid primary key,
    user_id      uuid        not null references app_user (id) on delete cascade,
    days         smallint    not null check (days between 1 and 127),
    start_minute integer     not null check (start_minute between 0 and 1439),
    end_minute   integer     not null check (end_minute between 0 and 1439),
    position     integer     not null default 0,
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now(),
    check (start_minute <> end_minute)
);

create index quiet_period_user on quiet_period (user_id, position);

alter table quiet_period enable row level security;
create policy quiet_period_own_rows on quiet_period
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on quiet_period to ${app_role};
