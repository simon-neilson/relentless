-- How each attempt to connect a person's own AI ended (SPEC FR-OWN-03): saved, or cancelled by the
-- person while its check ran. Whichever writes the attempt's row first wins, so a cancel can't race a
-- save on another server: a cancelled attempt never saves, and a cancel that comes too late says so.

-- The attempt is the app's own token, like an idempotency key, and counts only for its person.
create table own_ai_attempt (
    user_id  uuid        not null references app_user (id) on delete cascade,
    attempt  text        not null check (length(attempt) between 1 and 100),
    outcome  text        not null check (outcome in ('SAVED', 'CANCELLED')),
    at       timestamptz not null default now(),
    primary key (user_id, attempt)
);

create index own_ai_attempt_user_at on own_ai_attempt (user_id, at);

alter table own_ai_attempt enable row level security;
create policy own_ai_attempt_own_rows on own_ai_attempt
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

revoke all on own_ai_attempt from ${app_role};
grant select, insert, delete on own_ai_attempt to ${app_role};
