-- The block interview (FR-TRN-31 to FR-TRN-38): the coach builds a training block from a few
-- questions. One is open at a time; it ends when the block is used in the builder or thrown away.

create table block_interview (
    id            uuid primary key,
    user_id       uuid        not null references app_user (id) on delete cascade,
    status        text        not null check (status in ('OPEN', 'USED', 'DISCARDED')),
    -- The brief, the choices, questions and answers, and every version of the drafted block, as
    -- JSON. Always ciphertext from FieldCipher: answers can mention health (SPEC §9.2).
    state         text        not null,
    version       integer     not null default 0,
    created_at    timestamptz not null default now(),
    updated_at    timestamptz not null default now()
);

create index block_interview_user_status on block_interview (user_id, status, updated_at desc);

alter table block_interview enable row level security;
create policy block_interview_own_rows on block_interview
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on block_interview to ${app_role};
