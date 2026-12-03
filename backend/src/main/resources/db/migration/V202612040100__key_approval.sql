-- Approve a new device from one that's unlocked (SPEC FR-KEY-05, ADR 0011 decision 5). The new
-- device, signed in but holding no copy of the key, makes an X25519 key pair and shows a six-digit
-- code. An unlocked device of the same account sends the code; the server then makes the new device
-- a copy of its own, tied to its session, and seals that copy's secret to its public key. Only the
-- new device can open it. A request lives 10 minutes, and five wrong codes void the account's
-- waiting requests.
create table key_approval (
    id          uuid primary key,
    user_id     uuid        not null references app_user (id) on delete cascade,
    -- The new device's session: its copy opens only for it, and only it collects the result.
    session_id  uuid        not null,
    -- What the new device will be listed as.
    label       text        not null check (length(label) between 1 and 100),
    -- SHA-256 of the account and the code. The code itself isn't kept.
    code_hash   bytea       not null,
    -- The new device's X25519 public key, 32 bytes.
    public_key  bytea       not null check (length(public_key) = 32),
    -- The new copy's id and secret, sealed to public_key; set once approved, gone once collected.
    sealed      bytea,
    wrong_codes integer     not null default 0,
    expires_at  timestamptz not null,
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now()
);

create index key_approval_user on key_approval (user_id);

alter table key_approval enable row level security;
create policy key_approval_own_rows on key_approval
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on key_approval to ${app_role};
