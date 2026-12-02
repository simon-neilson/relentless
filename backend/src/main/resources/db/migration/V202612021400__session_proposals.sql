-- Categories and session types the coach or the Log assistant proposes (FR-TRN-39). Nothing is
-- saved until the person says yes: accepting one adds the category or type, and logs the session
-- they said they did with it, if the proposal carries one.

create table session_proposal (
    id               uuid primary key,
    user_id          uuid        not null references app_user (id) on delete cascade,
    -- What's proposed: {"category": {...}} for a category, {"categoryKey" or "category", "type",
    -- "session"} for a type. The person's own words, so it's encrypted with their data key.
    payload          text        not null,
    reason           text        not null,
    status           text        not null check (status in ('PENDING', 'ACCEPTED', 'REJECTED')),
    -- What proposed it: COACH or ASSISTANT.
    source           text        not null check (source in ('COACH', 'ASSISTANT')),
    decided_at       timestamptz,
    created_at       timestamptz not null default now()
);

create index session_proposal_user_status on session_proposal (user_id, status, created_at desc);

alter table session_proposal enable row level security;
create policy session_proposal_own_rows on session_proposal
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

revoke all on session_proposal from ${app_role};
grant select, insert, update, delete on session_proposal to ${app_role};
