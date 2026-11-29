-- Logged training sessions, their sets and personal records (FR-TRN-07 to FR-TRN-15, SPEC §8.4).
--
-- Ids of sessions, exercises and sets are made on the phone, so a session logged offline syncs
-- later without duplicates (FR-TRN-15, NFR-REL-01).

create table workout_session (
    id                  uuid primary key,
    user_id             uuid          not null references app_user (id) on delete cascade,
    block_id            uuid references block (id) on delete set null,
    week_no             integer check (week_no between 1 and 12),
    session_template_id uuid references session_template (id) on delete set null,
    -- The template's name when it started (Push), or the user's name for a free session.
    name                text          not null check (length(name) between 1 and 40),
    started_at          timestamptz   not null,
    ended_at            timestamptz,
    -- The day it counts for, in the user's timezone.
    occurred_on         date          not null,
    status              text          not null check (status in ('ACTIVE', 'FINISHED')),
    -- Set when it finishes, and kept up to date if sets are edited afterwards.
    volume              numeric(10, 2),
    previous_session_id uuid references workout_session (id) on delete set null,
    previous_volume     numeric(10, 2),
    active_kcal         integer check (active_kcal >= 0),
    kcal_source         text check (kcal_source in ('WATCH', 'LEARNED', 'DEFAULT')),
    -- The activity entry that carries the session's calories into the day (FR-TRN-14).
    activity_entry_id   uuid,
    notes               text          not null default '' check (length(notes) <= 1000),
    created_at          timestamptz   not null default now(),
    updated_at          timestamptz   not null default now(),
    check (ended_at is null or ended_at >= started_at)
);

create index workout_session_user_started on workout_session (user_id, started_at desc);
create unique index workout_session_one_active on workout_session (user_id) where status = 'ACTIVE';

alter table workout_session enable row level security;
create policy workout_session_own_rows on workout_session
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

-- The exercises of one session, in order: copied from the template when it starts, then swapped,
-- added or removed as the session goes (FR-TRN-12). The template itself never changes.
create table workout_exercise (
    id                   uuid primary key,
    user_id              uuid        not null references app_user (id) on delete cascade,
    session_id           uuid        not null references workout_session (id) on delete cascade,
    ord                  integer     not null check (ord between 0 and 49),
    exercise_id          uuid        not null references exercise (id),
    template_exercise_id uuid references template_exercise (id) on delete set null,
    planned_sets         integer     not null check (planned_sets between 0 and 12),
    rep_min              integer     not null check (rep_min between 1 and 100),
    rep_max              integer     not null check (rep_max between 1 and 100),
    rest_s               integer     not null check (rest_s between 0 and 900),
    superset_with_next   boolean     not null default false,
    created_at           timestamptz not null default now(),
    updated_at           timestamptz not null default now(),
    check (rep_min <= rep_max)
);

create index workout_exercise_session on workout_exercise (session_id);

alter table workout_exercise enable row level security;
create policy workout_exercise_own_rows on workout_exercise
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

create table set_entry (
    id                   uuid primary key,
    user_id              uuid          not null references app_user (id) on delete cascade,
    session_id           uuid          not null references workout_session (id) on delete cascade,
    workout_exercise_id  uuid          not null references workout_exercise (id) on delete cascade,
    exercise_id          uuid          not null references exercise (id),
    template_exercise_id uuid references template_exercise (id) on delete set null,
    set_no               integer       not null check (set_no between 1 and 30),
    kind                 text          not null check (kind in ('WARMUP', 'WORKING', 'DROP')),
    -- Both are kept, so history stays right if the rule or bodyweight changes later (FR-TRN-22).
    load_entered         numeric(7, 2) not null check (load_entered >= 0),
    load_counted         numeric(7, 2) not null check (load_counted >= 0),
    bodyweight_used      numeric(5, 2),
    weight_rule          text          not null,
    reps                 integer       not null check (reps between 0 and 200),
    rpe                  numeric(3, 1) check (rpe between 1 and 10),
    suggested_load       numeric(7, 2),
    suggested_reps       integer,
    completed_at         timestamptz   not null,
    rest_s_actual        integer check (rest_s_actual >= 0),
    notes                text          not null default '' check (length(notes) <= 300),
    created_at           timestamptz   not null default now(),
    updated_at           timestamptz   not null default now(),
    unique (workout_exercise_id, set_no)
);

create index set_entry_exercise on set_entry (user_id, exercise_id);
create index set_entry_session on set_entry (session_id);

alter table set_entry enable row level security;
create policy set_entry_own_rows on set_entry
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

-- Records set by a finished session (FR-TRN-13, SPEC §5.6).
create table personal_record (
    id             uuid primary key,
    user_id        uuid          not null references app_user (id) on delete cascade,
    session_id     uuid          not null references workout_session (id) on delete cascade,
    exercise_id    uuid references exercise (id) on delete cascade,
    kind           text          not null check (kind in
                       ('HEAVIEST_LOAD', 'BEST_E1RM', 'MOST_REPS_AT_LOAD', 'EXERCISE_VOLUME', 'SESSION_VOLUME')),
    value          numeric(10, 2) not null,
    -- For MOST_REPS_AT_LOAD, the load the reps were done at.
    at_load        numeric(7, 2),
    previous_value numeric(10, 2),
    set_entry_id   uuid references set_entry (id) on delete set null,
    achieved_at    timestamptz   not null,
    created_at     timestamptz   not null default now(),
    updated_at     timestamptz   not null default now()
);

create index personal_record_session on personal_record (session_id);

alter table personal_record enable row level security;
create policy personal_record_own_rows on personal_record
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on workout_session to ${app_role};
grant select, insert, update, delete on workout_exercise to ${app_role};
grant select, insert, update, delete on set_entry to ${app_role};
grant select, insert, update, delete on personal_record to ${app_role};
