-- Context sections (FR-CTX-01, FR-CTX-02, SPEC §8.4): what the user has told their coach,
-- one row per section. Sections of the default types are created empty, from
-- context/section-templates.yml, the first time a user's context is read.
--
-- body_md is plain text for now and nothing can write to it yet. Field encryption for
-- sensitive types and the version history arrive with the editor.
create table context_section (
    id         uuid primary key,
    user_id    uuid        not null references app_user (id) on delete cascade,
    type       text        not null check (type ~ '^[a-z][a-z0-9_]{0,39}$'),
    title      text        not null check (length(title) between 1 and 80),
    body_md    text        not null default '',
    valid_from date,
    valid_to   date,
    -- The AI tasks that receive this section (FR-CTX-05).
    task_scope text[]      not null default '{}',
    status     text        not null default 'DRAFT' check (status in ('DRAFT', 'ACTIVE', 'ARCHIVED')),
    version    integer     not null default 1 check (version > 0),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    check (valid_from is null or valid_to is null or valid_from <= valid_to),
    -- One section per type for each user.
    unique (user_id, type)
);

alter table context_section enable row level security;
create policy context_section_own_rows on context_section
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on context_section to ${app_role};
