-- The guided context interview (FR-INT-02 to FR-INT-09): one per section at a time, paused and
-- resumed as the user likes, ending in a drafted section text for the user to edit and approve.

create table interview (
    id              uuid primary key,
    user_id         uuid        not null references app_user (id) on delete cascade,
    section_id      uuid        not null references context_section (id) on delete cascade,
    status          text        not null check (status in ('ACTIVE', 'PAUSED', 'REVIEW', 'FINISHED', 'ABANDONED')),
    -- Set when only one checklist item is being re-interviewed (FR-INT-09).
    focus_item_key  text check (focus_item_key ~ '^[a-z][a-z0-9_]{0,39}$'),
    -- The questions, answers, pending question and draft, as JSON. Ciphertext from FieldCipher when
    -- state_encrypted: interviews about a sensitive section (SPEC §9.2).
    state           text        not null,
    state_encrypted boolean     not null default false,
    version         integer     not null default 0,
    created_at      timestamptz not null default now(),
    updated_at      timestamptz not null default now()
);

create index interview_user_section on interview (user_id, section_id);

alter table interview enable row level security;
create policy interview_own_rows on interview
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on interview to ${app_role};
