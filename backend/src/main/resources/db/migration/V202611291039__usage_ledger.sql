-- The usage ledger (SPEC §6.8, §8.4): one row per call to Claude, with the tokens it used and its
-- estimated cost in A$. It drives the monthly budget (FR-SET-04) and the usage screen (FR-AI-05).
-- It holds no prompt or response content.

create table usage_ledger (
    id                 uuid primary key,
    user_id            uuid           not null references app_user (id) on delete cascade,
    -- The AI task of SPEC §6.2, such as briefing or ask.
    task               text           not null check (task ~ '^[a-z][a-z0-9_]{0,39}$'),
    -- The model that answered, which after a refusal fallback can differ from the one asked.
    model              text           not null check (length(model) between 1 and 100),
    input_tokens       bigint         not null default 0 check (input_tokens >= 0),
    output_tokens      bigint         not null default 0 check (output_tokens >= 0),
    cache_read_tokens  bigint         not null default 0 check (cache_read_tokens >= 0),
    cache_write_tokens bigint         not null default 0 check (cache_write_tokens >= 0),
    est_cost_aud       numeric(12, 6) not null check (est_cost_aud >= 0),
    latency_ms         integer        not null default 0 check (latency_ms >= 0),
    -- Retried on the task's escalation model (FR-AI-03).
    escalated          boolean        not null default false,
    -- Answered from the library or estimate cache instead of a new estimate (FR-FOOD-09).
    estimate_reused    boolean        not null default false,
    outcome            text           not null default 'OK' check (outcome in ('OK', 'REFUSED', 'FAILED')),
    at                 timestamptz    not null,
    created_at         timestamptz    not null default now(),
    updated_at         timestamptz    not null default now()
);

create index usage_ledger_user_at on usage_ledger (user_id, at);

alter table usage_ledger enable row level security;
create policy usage_ledger_own_rows on usage_ledger
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

-- Usage is recorded, never changed. Delete is for the 24-month retention sweep (SPEC §9.5) and
-- account deletion.
-- Neon's default privileges would give the app role full DML, so start from nothing.
revoke all on usage_ledger from ${app_role};
grant select, insert, delete on usage_ledger to ${app_role};
