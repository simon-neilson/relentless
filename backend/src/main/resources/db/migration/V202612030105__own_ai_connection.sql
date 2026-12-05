-- A person's own AI (SPEC §4.24, D55, ADR 0013): their provider, key and three models. One per
-- person. The key and a self-hosted address are encrypted with the person's data key (FieldCipher),
-- like the sensitive health class (§9.2), and never returned once saved (FR-OWN-06).

alter table consent drop constraint consent_kind_check;
alter table consent add constraint consent_kind_check
    check (kind in ('TERMS', 'PRIVACY', 'HEALTH_DATA', 'AI_PROCESSING', 'BODY_PHOTOS', 'OWN_AI'));

create table own_ai_connection (
    id                uuid primary key,
    user_id           uuid        not null unique references app_user (id) on delete cascade,
    -- From ai/providers.yml (FR-OWN-01).
    provider          text        not null check (provider ~ '^[a-z][a-z0-9-]{0,39}$'),
    -- Encrypted; only for providers whose address the person gives (self-hosted and other).
    base_url          text,
    -- Encrypted; null when the provider needs no key.
    api_key           text,
    key_last4         text        check (key_last4 is null or length(key_last4) <= 4),
    quick_model       text        not null check (length(quick_model) between 1 and 200),
    everyday_model    text        not null check (length(everyday_model) between 1 and 200),
    strongest_model   text        not null check (length(strongest_model) between 1 and 200),
    -- What happens to a request its model can't handle (FR-OWN-04).
    when_unable       text        not null check (when_unable in ('RELENTLESS', 'OFF')),
    -- Each model's abilities from the last check (FR-OWN-03); null until it's run.
    checks            jsonb,
    checked_at        timestamptz,
    last_ok_at        timestamptz,
    -- A reason code only, never the provider's message (FR-OWN-05).
    last_failure_code text,
    last_failure_at   timestamptz,
    created_at        timestamptz not null default now(),
    updated_at        timestamptz not null default now()
);

alter table own_ai_connection enable row level security;
create policy own_ai_connection_own_rows on own_ai_connection
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

revoke all on own_ai_connection from ${app_role};
grant select, insert, update, delete on own_ai_connection to ${app_role};
