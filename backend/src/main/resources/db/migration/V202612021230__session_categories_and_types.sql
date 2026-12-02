-- Session categories and types as data (SPEC FR-TRN-39, §8.4, D38). Each person gets their own copy
-- of the starter categories and types on first use (training/session-categories.yml and
-- training/session-types.yml), as with measurement types (ADR 0001). Nothing here names one.

create table session_category (
    id              uuid primary key,
    user_id         uuid        not null references app_user (id) on delete cascade,
    -- A slug that never changes when the category is renamed; it names the category's metrics.
    key             text        not null check (key ~ '^[a-z][a-z0-9_]{0,39}$'),
    name            text        not null check (length(name) between 1 and 60),
    icon            text        not null default '' check (length(icon) <= 40),
    description     text        not null default '' check (length(description) <= 500),
    burns_energy    boolean     not null,
    -- Its sessions' minutes are active minutes and their burn a workout's (FR-TRN-41).
    exercise        boolean     not null,
    -- How the coach treats its sessions, read before it plans or reviews one.
    coach_brief     text        not null default '' check (length(coach_brief) <= 1000),
    -- Prompts during a session (FR-NOT-05): [{"text": "...", "everyMinutes": 20}].
    prompts         jsonb       not null default '[]',
    clinician_plans boolean     not null default false,
    -- The starter file version it came from; null for one the person made.
    starter_version integer,
    archived_at     timestamptz,
    created_at      timestamptz not null default now(),
    updated_at      timestamptz not null default now(),
    unique (user_id, key)
);

alter table session_category enable row level security;
create policy session_category_own_rows on session_category
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on session_category to ${app_role};

create table session_type (
    id              uuid primary key,
    user_id         uuid        not null references app_user (id) on delete cascade,
    category_id     uuid        not null references session_category (id) on delete cascade,
    key             text        not null check (key ~ '^[a-z][a-z0-9_]{0,39}$'),
    name            text        not null check (length(name) between 1 and 60),
    icon            text        check (length(icon) <= 40),
    -- The other words for it, typed in Log or sent by a hub (FR-TRN-39).
    aliases         text[]      not null default '{}',
    -- The quantities an exercise new to the type records (FR-TRN-40).
    set_records     text[]      not null default '{}',
    -- Named totals: [{"key", "name", "unit", "from", "report", "per"}] (FR-TRN-39, FR-TRN-40).
    totals          jsonb       not null default '[]',
    headline_total  text,
    better          text        not null default 'NEITHER' check (better in ('MORE', 'LESS', 'NEITHER')),
    -- Each null to follow the category.
    burns_energy    boolean,
    exercise        boolean,
    prompts         jsonb,
    starter_version integer,
    archived_at     timestamptz,
    created_at      timestamptz not null default now(),
    updated_at      timestamptz not null default now(),
    unique (user_id, key)
);

create index session_type_category on session_type (category_id);

alter table session_type enable row level security;
create policy session_type_own_rows on session_type
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on session_type to ${app_role};

-- Set when the person picks the type, Train writes it, or a source's mapping gives it. When null, an
-- entry's type is found from its word through the types' other words (FR-TRN-39).
alter table activity_entry add column session_type_id uuid references session_type (id) on delete set null;
alter table exercise add column session_type_id uuid references session_type (id) on delete set null;
alter table session_template add column session_type_id uuid references session_type (id) on delete set null;
alter table workout_session add column session_type_id uuid references session_type (id) on delete set null;
