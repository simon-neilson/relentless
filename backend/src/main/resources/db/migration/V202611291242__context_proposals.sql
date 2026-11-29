-- Coach-proposed context edits (FR-CTX-08). The coach may suggest a change to a section, such as
-- "Phase 1 target reached". It's never applied until the user accepts it, and then only through
-- the context service, as a new version of the section.

create table context_proposal (
    id               uuid primary key,
    user_id          uuid        not null references app_user (id) on delete cascade,
    section_id       uuid        not null references context_section (id) on delete cascade,
    -- The section's version the change was written against. Accepting only works while the section
    -- is still at this version.
    base_version     integer     not null check (base_version >= 1),
    -- The whole new text and why, both encrypted with the user's data key.
    body_md          text        not null,
    reason           text        not null,
    status           text        not null check (status in ('PENDING', 'ACCEPTED', 'REJECTED', 'SUPERSEDED')),
    -- The briefing, review or answer the coach proposed it in, if any.
    source_output_id uuid references coach_output (id) on delete set null,
    decided_at       timestamptz,
    created_at       timestamptz not null default now(),
    updated_at       timestamptz not null default now()
);

create index context_proposal_user_status on context_proposal (user_id, status, created_at desc);

alter table context_proposal enable row level security;
create policy context_proposal_own_rows on context_proposal
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

revoke all on context_proposal from ${app_role};
grant select, insert, update, delete on context_proposal to ${app_role};
