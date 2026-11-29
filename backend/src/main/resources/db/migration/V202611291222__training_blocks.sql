-- Blocks of session templates repeated for a number of weeks (FR-TRN-04 to FR-TRN-06, SPEC §8.4).

create table block (
    id                   uuid primary key,
    user_id              uuid        not null references app_user (id) on delete cascade,
    name                 text        not null check (length(name) between 1 and 60),
    weeks                integer     not null check (weeks between 1 and 12),
    start_date           date,
    -- PLANNED until it starts, ACTIVE while it runs (one at a time), then COMPLETED.
    status               text        not null check (status in ('PLANNED', 'ACTIVE', 'COMPLETED')),
    copied_from_block_id uuid references block (id) on delete set null,
    ended_at             timestamptz,
    created_at           timestamptz not null default now(),
    updated_at           timestamptz not null default now()
);

create unique index block_one_active on block (user_id) where status = 'ACTIVE';

alter table block enable row level security;
create policy block_own_rows on block
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

create table session_template (
    id         uuid primary key,
    user_id    uuid        not null references app_user (id) on delete cascade,
    block_id   uuid        not null references block (id) on delete cascade,
    ord        integer     not null check (ord between 0 and 6),
    name       text        not null check (length(name) between 1 and 40),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

alter table session_template enable row level security;
create policy session_template_own_rows on session_template
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

create table template_exercise (
    id                  uuid primary key,
    user_id             uuid          not null references app_user (id) on delete cascade,
    session_template_id uuid          not null references session_template (id) on delete cascade,
    ord                 integer       not null check (ord between 0 and 29),
    exercise_id         uuid          not null references exercise (id),
    sets                integer       not null check (sets between 1 and 6),
    rep_min             integer       not null check (rep_min between 1 and 100),
    rep_max             integer       not null check (rep_max between 1 and 100),
    -- Null means the exercise's own default rest.
    rest_s              integer check (rest_s between 0 and 900),
    -- The entered load to suggest when there is no history (SPEC §5.6, step 4).
    start_load          numeric(7, 2) check (start_load >= 0),
    -- Done back to back with the next exercise in the session.
    superset_with_next  boolean       not null default false,
    notes               text          not null default '' check (length(notes) <= 300),
    created_at          timestamptz   not null default now(),
    updated_at          timestamptz   not null default now(),
    check (rep_min <= rep_max)
);

create index template_exercise_exercise on template_exercise (exercise_id);

alter table template_exercise enable row level security;
create policy template_exercise_own_rows on template_exercise
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on block to ${app_role};
grant select, insert, update, delete on session_template to ${app_role};
grant select, insert, update, delete on template_exercise to ${app_role};
