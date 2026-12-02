-- A session type's named totals that nothing else holds (SPEC §6 session_total, FR-TRN-40,
-- FR-SRC-04). The first are figures a connected source brings with no session behind them, such as
-- a progress count on a page someone shares: saved on the day it was read, never as a session.
-- Nothing here names a source, a type or a total.
create table session_total (
    id                uuid primary key,
    user_id           uuid          not null references app_user (id) on delete cascade,
    session_type_id   uuid          not null references session_type (id) on delete cascade,
    -- The session it belongs to; null for a figure with no session behind it, the only kind so far.
    activity_entry_id uuid          references activity_entry (id) on delete cascade,
    occurred_on       date          not null,
    -- The key of the type's total.
    name              text          not null check (name ~ '^[a-z][a-z0-9_]{0,39}$'),
    value             numeric(14, 4) not null check (value >= 0),
    unit              text          not null check (length(unit) between 1 and 20),
    -- The source's key in the registry (sources/sources.yml).
    source            text          not null check (source ~ '^[a-z][a-z0-9_]{0,39}$'),
    provenance        text          not null check (provenance in ('PRECISE', 'ESTIMATED')),
    created_at        timestamptz   not null default now(),
    updated_at        timestamptz   not null default now()
);

-- One reading of a total a day: a page read again the same day replaces what it read before.
create unique index session_total_one_a_day on session_total (user_id, session_type_id, name, occurred_on)
    where activity_entry_id is null;
create index session_total_by_day on session_total (user_id, occurred_on);

alter table session_total enable row level security;
create policy session_total_own_rows on session_total
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on session_total to ${app_role};
