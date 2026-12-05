-- The inbox (SPEC FR-KEY-07, ADR 0011): data that arrives for a Private account while no one is
-- there to unlock it, such as a connected source synced on the server. It's sealed to the account's
-- X25519 public key, so the server can add to the inbox but can't read it, and it's folded in on the
-- next request that brings the key. A Standard account's data is folded in at once and never waits.

-- The account's key pair, made when it goes Private. The private key is encrypted with the
-- account's own data key, so only an unlocked request can open the inbox.
alter table app_user
    add column public_key  bytea check (length(public_key) = 32),
    add column private_key bytea;

create table key_inbox (
    id         uuid primary key,
    user_id    uuid        not null references app_user (id) on delete cascade,
    -- Which kind of record it is, so the right code folds it in. Never what it holds.
    kind       text        not null check (kind ~ '^[a-z][a-z0-9_.]{0,63}$'),
    -- The record, sealed to app_user.public_key.
    sealed     bytea       not null,
    arrived_at timestamptz not null default now()
);

create index key_inbox_user on key_inbox (user_id, arrived_at);

alter table key_inbox enable row level security;
create policy key_inbox_own_rows on key_inbox
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, delete on key_inbox to ${app_role};
