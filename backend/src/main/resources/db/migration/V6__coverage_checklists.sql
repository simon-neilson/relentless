-- Coverage checklists (FR-INT-01, FR-INT-05): what each context section should cover, and how
-- far the user has got. The default items for each section type are configuration, in
-- context/coverage-templates.yml; these tables hold only what belongs to a user.

-- A checklist item the user added to one of their sections.
create table coverage_template (
    id                   uuid primary key,
    user_id              uuid        not null references app_user (id) on delete cascade,
    section_id           uuid        not null references context_section (id) on delete cascade,
    item_key             text        not null check (item_key ~ '^[a-z][a-z0-9_]{0,39}$'),
    label                text        not null check (length(label) between 1 and 120),
    prompt_hint          text        not null default '' check (length(prompt_hint) <= 300),
    importance           text        not null check (importance in ('CORE', 'USEFUL')),
    -- How long the item can go unreviewed once covered (FR-CTX-07); null means no interval.
    review_interval_days integer check (review_interval_days between 1 and 3650),
    created_at           timestamptz not null default now(),
    updated_at           timestamptz not null default now(),
    unique (section_id, item_key)
);

alter table coverage_template enable row level security;
create policy coverage_template_own_rows on coverage_template
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on coverage_template to ${app_role};

-- Where one checklist item of one section stands. No row means "not yet covered".
create table coverage_state (
    id             uuid primary key,
    user_id        uuid        not null references app_user (id) on delete cascade,
    section_id     uuid        not null references context_section (id) on delete cascade,
    -- A key from the section type's default checklist, or from coverage_template.
    item_key       text        not null check (item_key ~ '^[a-z][a-z0-9_]{0,39}$'),
    status         text        not null check (status in ('COVERED', 'PARTIAL', 'SKIPPED', 'NOT_RELEVANT')),
    note           text        not null default '',
    -- True when note holds ciphertext from FieldCipher: notes on a sensitive section (SPEC §9.2).
    note_encrypted boolean     not null default false,
    created_at     timestamptz not null default now(),
    updated_at     timestamptz not null default now(),
    unique (section_id, item_key)
);

alter table coverage_state enable row level security;
create policy coverage_state_own_rows on coverage_state
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on coverage_state to ${app_role};
