-- Your key (SPEC §4.23, D52, ADR 0011). Each account's data key is stored only as wrapped
-- copies, and any one copy unlocks it:
--   KMS       wrapped by Cloud KMS (or the local key outside production): Standard custody
--   DEVICE    wrapped by a secret kept in one signed-in phone's secure storage
--   PASSKEY   wrapped by a passkey's PRF output
--   RECOVERY  wrapped by the recovery code
-- An account with no KMS copy is in Private custody: only the person can unlock it.
--
-- This replaces user_data_key, whose rows become the KMS copies.
create table data_key_copy (
    id            uuid primary key,
    user_id       uuid        not null references app_user (id) on delete cascade,
    kind          text        not null check (kind in ('KMS', 'DEVICE', 'PASSKEY', 'RECOVERY')),
    -- The device's or passkey's name, shown in Settings → Privacy → Your key.
    label         text,
    -- The data key wrapped by this copy's secret, bound to the account and the copy's id.
    wrapped_key   bytea       not null,
    -- For KMS: the Cloud KMS key's name, or 'local'. For the others: how the secret was stretched.
    wrapped_by    text        not null,
    -- A passkey's credential id, so the app can ask for that passkey.
    credential_id text,
    -- A device copy's session (its refresh token family): it unlocks only for that session, and
    -- signing the device out removes it (FR-KEY-03).
    session_id    uuid,
    last_used_at  timestamptz,
    created_at    timestamptz not null default now(),
    updated_at    timestamptz not null default now()
);

create unique index data_key_copy_one_kms on data_key_copy (user_id) where kind = 'KMS';
create unique index data_key_copy_one_recovery on data_key_copy (user_id) where kind = 'RECOVERY';
create index data_key_copy_user on data_key_copy (user_id);

insert into data_key_copy (id, user_id, kind, wrapped_key, wrapped_by, created_at, updated_at)
select id, user_id, 'KMS', wrapped_key, wrapped_by, created_at, updated_at from user_data_key;

drop table user_data_key;

alter table data_key_copy enable row level security;
create policy data_key_copy_own_row on data_key_copy
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

-- Copies are added and removed; a copy's wrapped key never changes, only when it was last used.
grant select, insert, delete on data_key_copy to ${app_role};
grant update (last_used_at, updated_at) on data_key_copy to ${app_role};
