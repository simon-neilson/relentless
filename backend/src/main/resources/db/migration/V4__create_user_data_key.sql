-- Field-level encryption for the sensitive health class (SPEC §9.2, §9.3).
--
-- Envelope encryption: each user has one 256-bit data key, which encrypts their sensitive
-- fields. Only the wrapped form of that key is stored, here. A Cloud KMS key wraps and
-- unwraps it, so the database alone, or a backup of it, can't read those fields.
--
-- Deleting the user deletes this row, and without it nothing of theirs can be decrypted.
create table user_data_key (
    id          uuid primary key,
    user_id     uuid        not null unique references app_user (id) on delete cascade,
    wrapped_key bytea       not null,
    -- What wrapped it: the Cloud KMS key's name, or 'local' outside production.
    wrapped_by  text        not null,
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now()
);

alter table user_data_key enable row level security;
create policy user_data_key_own_row on user_data_key
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

-- A data key is written once and never changed.
grant select, insert on user_data_key to ${app_role};
