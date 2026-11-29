-- Uploads into context (FR-INT-07): a document or pasted text, mapped by Claude onto the user's
-- sections as proposals to review. The upload itself is never stored, only the proposals made
-- from it, and those always with field encryption, since an upload can hold anything (SPEC §9.2).

create table context_upload (
    id          uuid primary key,
    user_id     uuid        not null references app_user (id) on delete cascade,
    status      text        not null check (status in ('REVIEW', 'DONE', 'DISCARDED')),
    -- The file's name as the user gave it, or empty for pasted text. Encrypted with the proposals.
    source_name text        not null default '',
    -- The proposals as JSON: ciphertext from FieldCipher.
    proposals   text        not null,
    version     integer     not null default 0,
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now()
);

create index context_upload_user on context_upload (user_id, status);

alter table context_upload enable row level security;
create policy context_upload_own_rows on context_upload
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on context_upload to ${app_role};
