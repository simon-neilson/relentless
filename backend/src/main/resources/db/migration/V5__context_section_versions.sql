-- Editing context sections (FR-CTX-03, FR-CTX-04): every change keeps a version.

-- True when body_md holds ciphertext from FieldCipher (the sensitive health class, SPEC §9.2).
alter table context_section
    add column body_encrypted boolean not null default false;

-- A copy of the section as it stood at each version, for the history, differences and
-- restore. Never changed once written.
create table context_section_version (
    id             uuid primary key,
    user_id        uuid        not null references app_user (id) on delete cascade,
    section_id     uuid        not null references context_section (id) on delete cascade,
    version        integer     not null check (version > 0),
    title          text        not null,
    body_md        text        not null,
    body_encrypted boolean     not null,
    valid_from     date,
    valid_to       date,
    task_scope     text[]      not null,
    status         text        not null check (status in ('DRAFT', 'ACTIVE', 'ARCHIVED')),
    changed_by     text        not null check (changed_by in ('USER', 'COACH_APPROVED')),
    changed_at     timestamptz not null,
    created_at     timestamptz not null default now(),
    updated_at     timestamptz not null default now(),
    unique (section_id, version)
);

alter table context_section_version enable row level security;
create policy context_section_version_own_rows on context_section_version
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert on context_section_version to ${app_role};
