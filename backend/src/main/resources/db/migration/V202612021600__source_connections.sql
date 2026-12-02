-- Connected sources (SPEC §4.21, FR-SRC-01, FR-SRC-02). The sources themselves are configuration
-- (sources/sources.yml); a row here is one person's connection to one of them, with their choice of
-- which of their own session types its records become. Nothing here names a source or a type.
create table source_connection (
    id             uuid primary key,
    user_id        uuid        not null references app_user (id) on delete cascade,
    -- The source's key in the registry.
    source         text        not null check (source ~ '^[a-z][a-z0-9_]{0,39}$'),
    status         text        not null check (status in ('CONNECTED', 'FAILING')),
    -- A service's access token, encrypted with the person's data key (FR-SRC-05). Null for a source
    -- that has none, which is every source so far.
    token          text,
    -- Which of the person's session types each of the source's labels becomes:
    -- [{"label": "...", "name": "...", "sessionTypeId": "..."}]. A label that isn't here is never read.
    mapping        jsonb       not null default '[]',
    connected_at   timestamptz not null,
    last_synced_at timestamptz,
    last_error     text check (length(last_error) <= 500),
    created_at     timestamptz not null default now(),
    updated_at     timestamptz not null default now(),
    unique (user_id, source)
);

alter table source_connection enable row level security;
create policy source_connection_own_rows on source_connection
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on source_connection to ${app_role};
