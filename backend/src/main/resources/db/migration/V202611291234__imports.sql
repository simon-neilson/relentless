-- Bulk back-load (FR-BACK-06): an uploaded CSV, XLSX or text file, parsed in memory. The parsed rows
-- are kept, not the file. The import produces a draft, reviewed day by day before it's saved.

create table import_job (
    id                      uuid primary key,
    user_id                 uuid        not null references app_user (id) on delete cascade,
    file_name               text        not null check (length(file_name) between 1 and 255),
    kind                    text        not null check (kind in ('CSV', 'XLSX', 'TEXT')),
    -- The file's content hash: the same file uploaded again returns this job.
    sha256                  text        not null check (sha256 ~ '^[0-9a-f]{64}$'),
    status                  text        not null check (status in
                                ('NEEDS_MAPPING', 'MAPPED', 'QUEUED', 'RUNNING', 'READY', 'FAILED')),
    -- Each sheet's name, headers, row count, and whether it's a gym-block grid.
    sheets                  jsonb       not null,
    -- The sheet being imported.
    sheet                   text,
    -- The parsed rows of each table sheet, by sheet name.
    rows                    jsonb       not null,
    mapping                 jsonb,
    mapping_source          text check (mapping_source in ('DETECTED', 'AI', 'USER')),
    mode                    text check (mode in ('DAILY_TOTALS', 'ITEMISED')),
    draft_id                uuid references draft (id) on delete set null,
    -- The one-off import_map conversation that proposed the mapping or is itemising the notes.
    conversation_id         uuid,
    -- What itemising by Claude would cost, shown before it runs.
    estimated_cost_aud      numeric(12, 6),
    estimated_input_tokens  bigint,
    estimated_output_tokens bigint,
    estimated_days          integer,
    days_total              integer     not null default 0 check (days_total >= 0),
    days_done               integer     not null default 0 check (days_done >= 0),
    -- While itemising: the days being itemised and the items Claude has proposed so far.
    staged                  jsonb       not null default '{}',
    -- What the user should know: about the file ("file", such as a gym grid left for Train) and
    -- about the latest run ("run", such as days already imported).
    notes                   jsonb       not null default '{}',
    error                   text check (length(error) <= 500),
    created_at              timestamptz not null default now(),
    updated_at              timestamptz not null default now()
);
create unique index import_job_user_sha256_idx on import_job (user_id, sha256);
create index import_job_conversation_idx on import_job (conversation_id);

alter table import_job enable row level security;
create policy import_job_own_rows on import_job
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on import_job to ${app_role};
