-- Device health data from Health Connect (SPEC §4.14, §8.4): the tables M5 owns.
--
-- Steps, exercise, calories and measurements become ordinary entries (activity_entry, measurement),
-- written through the logging feature. These tables hold what has no entry of its own (sleep, heart
-- rate) and the bookkeeping that makes syncing idempotent (external_ref) and observable
-- (health_sync_state). Every table is user-owned, with row-level security as in V2.

-- The dedupe key for synced records (FR-DEV-04). One row per Health Connect record, or per day and
-- type for daily totals, which Health Connect works out itself and which have no record id.
create table external_ref (
    id              uuid primary key,
    user_id         uuid        not null references app_user (id) on delete cascade,
    source          text        not null check (source in ('health_connect')),
    -- The data type's key in the registry (sync/health-connect-types.yml), such as 'weight'.
    record_type     text        not null check (record_type ~ '^[a-zA-Z][a-zA-Z0-9]{0,39}$'),
    -- Health Connect's record id, or '<type>:<date>' for a daily total.
    external_id     text        not null check (length(external_id) between 1 and 200),
    -- What the record became, and how:
    --   own      an entry or row created from it
    --   merged   a measurement logged by hand that matched it (FR-DEV-06)
    --   attached a workout logged in the app that its exercise session overlaps (FR-DEV-06)
    entity_type     text        not null check (entity_type in
        ('activity_entry', 'measurement', 'sleep_session', 'workout_session')),
    entity_id       uuid        not null,
    link            text        not null check (link in ('own', 'merged', 'attached')),
    -- Changes whenever the record does (its last-modified time, or a daily total's value), so a
    -- record that hasn't changed is skipped.
    version         text        not null check (length(version) between 1 and 100),
    -- When the record happened: for counts per type and for "when did this type last arrive".
    record_start_at timestamptz not null,
    record_end_at   timestamptz not null,
    -- The app and device that wrote it, where Health Connect says (FR-DEV-05).
    data_origin     text check (length(data_origin) <= 200),
    device          text check (length(device) <= 200),
    created_at      timestamptz not null default now(),
    updated_at      timestamptz not null default now(),
    unique (user_id, source, external_id)
);

create index external_ref_entity on external_ref (user_id, entity_type, entity_id);
create index external_ref_type_time on external_ref (user_id, record_type, record_start_at);

alter table external_ref enable row level security;
create policy external_ref_own_rows on external_ref
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on external_ref to ${app_role};

-- A night's sleep, with its stages.
create table sleep_session (
    id          uuid primary key,
    user_id     uuid        not null references app_user (id) on delete cascade,
    -- The day the sleep belongs to: the date it ended, in the user's timezone.
    occurred_on date        not null,
    start_at    timestamptz not null,
    end_at      timestamptz not null check (end_at > start_at),
    -- [{"stage": "deep", "startAt": "...", "endAt": "..."}], in time order.
    stages      jsonb       not null default '[]'::jsonb,
    source      text        not null check (source in ('health_connect')),
    data_origin text check (length(data_origin) <= 200),
    device      text check (length(device) <= 200),
    external_id text        not null check (length(external_id) between 1 and 200),
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now(),
    unique (user_id, external_id)
);

create index sleep_session_day on sleep_session (user_id, occurred_on);

alter table sleep_session enable row level security;
create policy sleep_session_own_rows on sleep_session
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on sleep_session to ${app_role};

-- A day's heart rate, summarised on the phone from every sample of the day. Claude only ever sees
-- these summaries, never raw samples (FR-DEV-02).
create table hr_daily (
    id            uuid primary key,
    user_id       uuid        not null references app_user (id) on delete cascade,
    date          date        not null,
    min_bpm       smallint check (min_bpm between 20 and 260),
    avg_bpm       numeric(5, 1) check (avg_bpm between 20 and 260),
    max_bpm       smallint check (max_bpm between 20 and 260),
    -- The day's resting heart rate, from Health Connect's resting heart rate record.
    resting_bpm   smallint check (resting_bpm between 20 and 260),
    samples_count integer     not null default 0 check (samples_count >= 0),
    -- The day's last sample: when heart rate last arrived.
    last_sample_at timestamptz,
    created_at    timestamptz not null default now(),
    updated_at    timestamptz not null default now(),
    unique (user_id, date)
);

alter table hr_daily enable row level security;
create policy hr_daily_own_rows on hr_daily
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on hr_daily to ${app_role};

-- Raw heart-rate samples, kept only for sync.hrRawRetentionDays (30 by default; 0 keeps none).
-- Many rows a day, so the key is the sample itself rather than a generated id.
create table hr_sample (
    user_id    uuid        not null references app_user (id) on delete cascade,
    at         timestamptz not null,
    bpm        smallint    not null check (bpm between 20 and 260),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    primary key (user_id, at)
);

alter table hr_sample enable row level security;
create policy hr_sample_own_rows on hr_sample
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on hr_sample to ${app_role};

-- Where syncing stands for each data type, and the user's choice to switch it on or off.
create table health_sync_state (
    id             uuid primary key,
    user_id        uuid        not null references app_user (id) on delete cascade,
    record_type    text        not null check (record_type ~ '^[a-zA-Z][a-zA-Z0-9]{0,39}$'),
    -- Null follows the registry's default.
    enabled        boolean,
    last_synced_at timestamptz,
    -- Health Connect's changes token, so the next sync reads only what changed. Held here rather
    -- than on the phone, so a reinstall picks up where it left off.
    change_token   text check (length(change_token) <= 2000),
    -- A short error code from the phone or the server, never a message with data in it.
    last_error     text check (last_error ~ '^[a-z][a-z0-9_]{0,59}$'),
    last_error_at  timestamptz,
    created_at     timestamptz not null default now(),
    updated_at     timestamptz not null default now(),
    unique (user_id, record_type)
);

alter table health_sync_state enable row level security;
create policy health_sync_state_own_rows on health_sync_state
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on health_sync_state to ${app_role};
