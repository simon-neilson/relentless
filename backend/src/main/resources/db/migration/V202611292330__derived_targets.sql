-- Derived targets (FR-CTX-06): the measurable targets a context section implies. Claude proposes
-- them and the user confirms, edits or rejects each one; only confirmed targets reach the UI, the
-- engine and the coach. A target can't exist without its source section, so deleting the section
-- deletes its targets.

create table derived_target (
    id             uuid primary key,
    user_id        uuid           not null references app_user (id) on delete cascade,
    section_id     uuid           not null references context_section (id) on delete cascade,
    name           text           not null,
    -- Which part of the section the target comes from, in a sentence.
    rationale      text           not null default '',
    -- True when name and rationale hold ciphertext from FieldCipher: targets of a sensitive
    -- section (SPEC §9.2).
    text_encrypted boolean        not null default false,
    -- What is measured, as a stable key such as protein_g or weight_kg.
    metric         text           not null check (metric ~ '^[a-z][a-z0-9_.]{0,59}$'),
    comparator     text           not null check (comparator in ('AT_LEAST', 'AT_MOST', 'EQUAL', 'BETWEEN')),
    value          numeric(14, 4) not null,
    -- The upper bound of a BETWEEN target.
    value_high     numeric(14, 4),
    unit           text           not null default '' check (length(unit) <= 20),
    cadence        text           not null check (cadence in ('DAILY', 'WEEKLY', 'BY_DATE', 'ONGOING')),
    valid_from     date,
    valid_to       date,
    status         text           not null check (status in ('PROPOSED', 'CONFIRMED', 'REJECTED', 'RETIRED')),
    -- Who first put it forward.
    origin         text           not null check (origin in ('COACH', 'USER')),
    -- The version of the source section the target was derived from or last checked against.
    source_version integer        not null check (source_version > 0),
    version        integer        not null check (version > 0),
    created_at     timestamptz    not null default now(),
    updated_at     timestamptz    not null default now(),
    check (comparator <> 'BETWEEN' or (value_high is not null and value_high >= value)),
    check (valid_from is null or valid_to is null or valid_from <= valid_to)
);

create index derived_target_user_status on derived_target (user_id, status);
create index derived_target_section on derived_target (section_id);

alter table derived_target enable row level security;
create policy derived_target_own_rows on derived_target
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on derived_target to ${app_role};

-- A copy of the target as it stood at each version. Never changed once written.
create table derived_target_version (
    id             uuid primary key,
    user_id        uuid           not null references app_user (id) on delete cascade,
    target_id      uuid           not null references derived_target (id) on delete cascade,
    version        integer        not null check (version > 0),
    name           text           not null,
    rationale      text           not null,
    text_encrypted boolean        not null,
    metric         text           not null,
    comparator     text           not null,
    value          numeric(14, 4) not null,
    value_high     numeric(14, 4),
    unit           text           not null,
    cadence        text           not null,
    valid_from     date,
    valid_to       date,
    status         text           not null,
    changed_by     text           not null check (changed_by in ('COACH', 'USER')),
    changed_at     timestamptz    not null,
    created_at     timestamptz    not null default now(),
    updated_at     timestamptz    not null default now(),
    unique (target_id, version)
);

alter table derived_target_version enable row level security;
create policy derived_target_version_own_rows on derived_target_version
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert on derived_target_version to ${app_role};
