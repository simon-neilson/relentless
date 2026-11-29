-- The AI core (SPEC §6): per-user task settings, conversations kept exactly as returned, and the
-- usage ledger.

-- A user's changes to an AI task's settings (FR-AI-01, FR-SET-03). Only what they change is
-- stored; the defaults are in ai/tasks.yml.
create table ai_task_setting (
    id         uuid primary key,
    user_id    uuid        not null references app_user (id) on delete cascade,
    task       text        not null check (task ~ '^[a-z][a-z0-9_]{0,39}$'),
    -- Keys model, effort, escalation, maxOutputTokens, timeoutSeconds, enabled, contextScope.
    overrides  jsonb       not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    unique (user_id, task)
);

-- One task instance's conversation: an assistant conversation per day, a back-fill, a photo
-- (SPEC §6.5).
create table conversation (
    id           uuid primary key,
    user_id      uuid        not null references app_user (id) on delete cascade,
    task         text        not null check (task ~ '^[a-z][a-z0-9_]{0,39}$'),
    status       text        not null check (status in ('ACTIVE', 'WAITING', 'CLOSED')),
    -- The day it belongs to, for conversations kept per day.
    day          date,
    -- When the loop is paused on a question or a confirmation, what it's waiting for.
    pending      jsonb,
    -- A conversation that grew too long continues in a new one, seeded with a summary.
    continues    uuid references conversation (id) on delete set null,
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now()
);
create index conversation_user_task_day_idx on conversation (user_id, task, day);

-- Every message, exactly as sent or returned, thinking blocks included. Append-only: past turns
-- are never edited or trimmed, and are replayed unchanged.
create table conversation_message (
    id              uuid primary key,
    user_id         uuid        not null references app_user (id) on delete cascade,
    conversation_id uuid        not null references conversation (id) on delete cascade,
    seq             integer     not null check (seq >= 0),
    role            text        not null check (role in ('USER', 'ASSISTANT', 'SYSTEM')),
    -- The Messages API message, verbatim.
    content         jsonb       not null,
    -- For the chat screen: what the person said, or the coach's reply.
    display_text    text,
    -- For the chat screen: what was done in this message (entries logged, questions asked).
    events          jsonb,
    model           text,
    created_at      timestamptz not null default now(),
    updated_at      timestamptz not null default now(),
    unique (conversation_id, seq)
);

-- Every call to Claude, with its tokens and estimated A$ cost (SPEC §6.8, FR-AI-05).
create table usage_ledger (
    id                 uuid primary key,
    user_id            uuid           not null references app_user (id) on delete cascade,
    task               text           not null,
    model              text           not null,
    conversation_id    uuid,
    input_tokens       bigint         not null check (input_tokens >= 0),
    output_tokens      bigint         not null check (output_tokens >= 0),
    cache_read_tokens  bigint         not null check (cache_read_tokens >= 0),
    cache_write_tokens bigint         not null check (cache_write_tokens >= 0),
    est_cost_aud       numeric(12, 6) not null check (est_cost_aud >= 0),
    latency_ms         bigint         not null check (latency_ms >= 0),
    -- The call ran on the task's escalation model (FR-AI-03).
    escalated          boolean        not null,
    -- Known numbers reused from the library or estimate cache in this call (FR-FOOD-09).
    estimates_reused   integer        not null default 0 check (estimates_reused >= 0),
    stop_reason        text,
    at                 timestamptz    not null,
    created_at         timestamptz    not null default now(),
    updated_at         timestamptz    not null default now()
);
create index usage_ledger_user_at_idx on usage_ledger (user_id, at);

alter table ai_task_setting enable row level security;
create policy ai_task_setting_own_rows on ai_task_setting
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table conversation enable row level security;
create policy conversation_own_rows on conversation
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table conversation_message enable row level security;
create policy conversation_message_own_rows on conversation_message
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table usage_ledger enable row level security;
create policy usage_ledger_own_rows on usage_ledger
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on ai_task_setting to ${app_role};
grant select, insert, update on conversation to ${app_role};
-- Messages are append-only.
grant select, insert on conversation_message to ${app_role};
grant select, insert on usage_ledger to ${app_role};
