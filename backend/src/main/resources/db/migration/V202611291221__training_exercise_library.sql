-- The exercise library (FR-TRN-01, FR-TRN-02, FR-TRN-03, FR-TRN-22, SPEC §8.4).
--
-- Muscle groups and muscles are data. The system's own rows have no user_id and every user
-- can read them; a user can add muscles of their own. Exercises belong to one user.

create table muscle_group (
    id         uuid primary key,
    -- Null for the system's groups.
    user_id    uuid references app_user (id) on delete cascade,
    key        text        not null check (key ~ '^[a-z][a-z0-9_]{0,39}$'),
    name       text        not null check (length(name) between 1 and 40),
    ord        integer     not null default 0,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create unique index muscle_group_system_key on muscle_group (key) where user_id is null;
create unique index muscle_group_user_key on muscle_group (user_id, key) where user_id is not null;

create table muscle (
    id         uuid primary key,
    user_id    uuid references app_user (id) on delete cascade,
    group_id   uuid        not null references muscle_group (id) on delete cascade,
    key        text        not null check (key ~ '^[a-z][a-z0-9_]{0,39}$'),
    name       text        not null check (length(name) between 1 and 40),
    ord        integer     not null default 0,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create unique index muscle_system_key on muscle (key) where user_id is null;
create unique index muscle_user_key on muscle (user_id, key) where user_id is not null;

-- Everyone reads the system's rows; only the owner reads or changes their own.
alter table muscle_group enable row level security;
create policy muscle_group_read on muscle_group for select
    using (user_id is null or user_id = current_app_user_id());
create policy muscle_group_write on muscle_group for all
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table muscle enable row level security;
create policy muscle_read on muscle for select
    using (user_id is null or user_id = current_app_user_id());
create policy muscle_write on muscle for all
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on muscle_group to ${app_role};
grant select, insert, update, delete on muscle to ${app_role};

-- The system's groups and muscles (FR-TRN-03).
insert into muscle_group (id, key, name, ord) values
    (gen_random_uuid(), 'chest', 'Chest', 1),
    (gen_random_uuid(), 'back', 'Back', 2),
    (gen_random_uuid(), 'shoulders', 'Shoulders', 3),
    (gen_random_uuid(), 'arms', 'Arms', 4),
    (gen_random_uuid(), 'legs', 'Legs', 5),
    (gen_random_uuid(), 'core', 'Core', 6);

insert into muscle (id, group_id, key, name, ord)
select gen_random_uuid(), g.id, m.key, m.name, m.ord
from (values
    ('chest', 'upper_chest', 'Upper chest', 1),
    ('chest', 'mid_chest', 'Mid chest', 2),
    ('chest', 'lower_chest', 'Lower chest', 3),
    ('back', 'lats', 'Lats', 1),
    ('back', 'mid_back', 'Mid back', 2),
    ('back', 'upper_traps', 'Upper traps', 3),
    ('back', 'lower_back', 'Lower back', 4),
    ('shoulders', 'front_delts', 'Front delts', 1),
    ('shoulders', 'side_delts', 'Side delts', 2),
    ('shoulders', 'rear_delts', 'Rear delts', 3),
    ('arms', 'biceps', 'Biceps', 1),
    ('arms', 'triceps', 'Triceps', 2),
    ('arms', 'forearms', 'Forearms', 3),
    ('legs', 'quads', 'Quads', 1),
    ('legs', 'hamstrings', 'Hamstrings', 2),
    ('legs', 'glutes', 'Glutes', 3),
    ('legs', 'calves', 'Calves', 4),
    ('legs', 'adductors', 'Adductors', 5),
    ('legs', 'abductors', 'Abductors', 6),
    ('core', 'abs', 'Abs', 1),
    ('core', 'obliques', 'Obliques', 2)
) as m (group_key, key, name, ord)
join muscle_group g on g.key = m.group_key and g.user_id is null;

create table exercise (
    id             uuid primary key,
    user_id        uuid          not null references app_user (id) on delete cascade,
    name           text          not null check (length(name) between 1 and 80),
    aliases        text[]        not null default '{}',
    equipment      text          not null check (equipment in
                       ('MACHINE', 'CABLE', 'BARBELL', 'DUMBBELL', 'SMITH', 'BODYWEIGHT', 'OTHER')),
    -- How the entered weight is counted (FR-TRN-22, SPEC §5.6).
    weight_rule    text          not null check (weight_rule in
                       ('AS_SHOWN', 'DUMBBELL_PAIR', 'EACH_SIDE', 'BODYWEIGHT_MINUS', 'BODYWEIGHT_PLUS', 'BASE_PLUS')),
    -- The fixed base for BASE_PLUS, in kg.
    base_load      numeric(7, 2) check (base_load >= 0),
    weight_step    numeric(6, 2) not null check (weight_step > 0),
    default_rest_s integer       not null check (default_rest_s between 0 and 900),
    notes          text          not null default '' check (length(notes) <= 1000),
    -- False while the muscles, equipment, rule and step are a proposal the user hasn't checked.
    reviewed       boolean       not null default true,
    archived_at    timestamptz,
    -- Set when this exercise was merged into another; it is archived at the same time.
    merged_into_id uuid references exercise (id) on delete set null,
    created_at     timestamptz   not null default now(),
    updated_at     timestamptz   not null default now(),
    check (weight_rule <> 'BASE_PLUS' or base_load is not null)
);

-- Names are unique among a user's exercises in use, ignoring case.
create unique index exercise_name_in_use on exercise (user_id, lower(name)) where archived_at is null;

alter table exercise enable row level security;
create policy exercise_own_rows on exercise
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

create table exercise_muscle (
    exercise_id uuid        not null references exercise (id) on delete cascade,
    muscle_id   uuid        not null references muscle (id) on delete cascade,
    user_id     uuid        not null references app_user (id) on delete cascade,
    role        text        not null check (role in ('PRIMARY', 'SECONDARY')),
    created_at  timestamptz not null default now(),
    primary key (exercise_id, muscle_id)
);

alter table exercise_muscle enable row level security;
create policy exercise_muscle_own_rows on exercise_muscle
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on exercise to ${app_role};
grant select, insert, update, delete on exercise_muscle to ${app_role};
