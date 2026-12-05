-- Money from a bank file (SPEC §4.25, FR-MON-06): an import waits as a draft until the person
-- saves it, and a CSV's mapping is kept for files of the same shape. The file's text is encrypted
-- with the person's own key and cleared once the import is saved or discarded (FR-MON-15). Neither
-- table names a bank: a shape is a hash of the header's words.

create table money_import (
    id               uuid primary key,
    user_id          uuid        not null references app_user (id) on delete cascade,
    account_id       uuid references money_account (id),
    format           text        not null check (format in ('CSV', 'OFX', 'QIF')),
    file_name        bytea,
    -- The file's text, until it's saved or discarded.
    content          bytea,
    -- A CSV's column mapping (FR-MON-06): column numbers and a date layout, nothing from the file.
    mapping          jsonb,
    signature        text check (signature ~ '^[0-9a-f]{32}$'),
    status           text        not null check (status in ('DRAFT', 'SAVED')),
    new_records      integer     not null default 0,
    duplicates       integer     not null default 0,
    covered_from     date,
    covered_to       date,
    changeset_id     uuid,
    saved_at         timestamptz,
    created_at       timestamptz not null default now(),
    updated_at       timestamptz not null default now()
);
create index money_import_user on money_import (user_id, created_at);

create table money_file_mapping (
    id         uuid primary key,
    user_id    uuid        not null references app_user (id) on delete cascade,
    signature  text        not null check (signature ~ '^[0-9a-f]{32}$'),
    mapping    jsonb       not null,
    -- The account files of this shape went into last time.
    account_id uuid references money_account (id),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    unique (user_id, signature)
);

alter table money_import enable row level security;
create policy money_import_own_rows on money_import
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table money_file_mapping enable row level security;
create policy money_file_mapping_own_rows on money_file_mapping
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

-- A draft is thrown away when it's discarded or left a week; a saved mapping is only ever written over.
grant select, insert, update, delete on money_import to ${app_role};
grant select, insert, update on money_file_mapping to ${app_role};
