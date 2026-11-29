-- Entries and changesets (SPEC §8.4; FR-FOOD-06, FR-FOOD-07, FR-ACT-02, FR-MEAS-01 to FR-MEAS-05,
-- FR-HIST-01, FR-HIST-02).
--
-- Every entry table is user-owned, soft-deleted (deleted_at) and changed only through a changeset,
-- which keeps the before-and-after state of each entry it touched (entity_revision).

-- A calendar day in the user's timezone. Only open and closed are stored; "unlogged" and
-- "reconstructed" are worked out from the day's entries (EntryService).
create table day (
    id         uuid primary key,
    user_id    uuid        not null references app_user (id) on delete cascade,
    date       date        not null,
    status     text        not null check (status in ('OPEN', 'CLOSED')),
    closed_at  timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    unique (user_id, date)
);

-- A group of changes made together: one chat log, a form save, an import, a sync, an undo.
create table changeset (
    id              uuid primary key,
    user_id         uuid        not null references app_user (id) on delete cascade,
    origin          text        not null check (origin in ('CHAT', 'FORM', 'PHOTO', 'IMPORT', 'BACKFILL', 'SYNC',
                                                           'COACH', 'WORKOUT', 'UNDO', 'REVERT')),
    description     text        not null check (length(description) between 1 and 300),
    -- Set by write tools and retried requests, so the same change is never applied twice.
    idempotency_key text check (length(idempotency_key) between 1 and 100),
    conversation_id uuid,
    -- The changeset this one undid, for UNDO changesets.
    undoes          uuid references changeset (id) on delete set null,
    -- Set when this changeset has been undone, with the changeset that undid it.
    reverted_at     timestamptz,
    reverted_by     uuid references changeset (id) on delete set null,
    created_at      timestamptz not null default now(),
    updated_at      timestamptz not null default now(),
    unique (user_id, idempotency_key)
);
create index changeset_user_created_idx on changeset (user_id, created_at);

-- The state of one entity before and after a changeset. Null before means it was created; the
-- state is the stored form, so encrypted values stay encrypted here too.
create table entity_revision (
    id                 uuid primary key,
    user_id            uuid        not null references app_user (id) on delete cascade,
    changeset_id       uuid        not null references changeset (id) on delete cascade,
    seq                integer     not null check (seq >= 0),
    entity_type        text        not null check (entity_type ~ '^[a-z][a-z0-9_]{0,39}$'),
    entity_id          uuid        not null,
    -- The entry's date before and after, so a day or a range can be put back (FR-HIST-03).
    occurred_on_before date,
    occurred_on_after  date,
    before             jsonb,
    after              jsonb,
    created_at         timestamptz not null default now(),
    updated_at         timestamptz not null default now(),
    unique (changeset_id, seq)
);
create index entity_revision_entity_idx on entity_revision (user_id, entity_type, entity_id);
create index entity_revision_before_idx on entity_revision (user_id, occurred_on_before);
create index entity_revision_after_idx on entity_revision (user_id, occurred_on_after);

-- What a user measures (FR-MEAS-01, FR-MEAS-04). Each user gets their own copy of the seeded types
-- (logging/measurement-types.yml) on first use, because definitions are theirs to confirm and edit.
create table measurement_type (
    id                      uuid primary key,
    user_id                 uuid        not null references app_user (id) on delete cascade,
    key                     text        not null check (key ~ '^[a-z][a-z0-9_]{0,39}$'),
    label                   text        not null check (length(label) between 1 and 60),
    unit                    text        not null check (length(unit) <= 20),
    value_kind              text        not null check (value_kind in ('NUMBER', 'PAIR', 'TEXT')),
    aliases                 text[]      not null default '{}',
    -- Values of a sensitive type are stored with field-level encryption (SPEC §9.2).
    sensitive               boolean     not null default false,
    seeded                  boolean     not null default false,
    def_what                text        not null default '' check (length(def_what) <= 500),
    def_how                 text        not null default '' check (length(def_how) <= 500),
    def_timing              text        not null default '' check (length(def_timing) <= 500),
    def_equipment           text        not null default '' check (length(def_equipment) <= 500),
    definition_version      integer     not null default 1 check (definition_version > 0),
    -- When the user confirmed the definition; seeded definitions start unconfirmed.
    definition_confirmed_at timestamptz,
    archived_at             timestamptz,
    created_at              timestamptz not null default now(),
    updated_at              timestamptz not null default now(),
    unique (user_id, key)
);

-- Every version of a type's definition (FR-MEAS-05). Values record the version they were taken under.
create table measurement_type_version (
    id                     uuid primary key,
    user_id                uuid        not null references app_user (id) on delete cascade,
    type_id                uuid        not null references measurement_type (id) on delete cascade,
    version                integer     not null check (version > 0),
    def_what               text        not null,
    def_how                text        not null,
    def_timing             text        not null,
    def_equipment          text        not null,
    -- The user says values under this version compare with the previous one's.
    equivalent_to_previous boolean     not null default false,
    changed_at             timestamptz not null,
    created_at             timestamptz not null default now(),
    updated_at             timestamptz not null default now(),
    unique (type_id, version)
);

create table food_entry (
    id              uuid primary key,
    user_id         uuid        not null references app_user (id) on delete cascade,
    occurred_on     date        not null,
    occurred_at     timestamptz,
    meal_slot       text        not null check (meal_slot in ('BREAKFAST', 'LUNCH', 'DINNER', 'SNACK', 'DRINK')),
    description     text        not null check (length(description) between 1 and 200),
    quantity        numeric(9, 2) check (quantity > 0),
    unit            text check (length(unit) <= 30),
    kcal            numeric(7, 1) not null check (kcal >= 0),
    protein_g       numeric(6, 1) check (protein_g >= 0),
    carbs_g         numeric(6, 1) check (carbs_g >= 0),
    fat_g           numeric(6, 1) check (fat_g >= 0),
    sugar_g         numeric(6, 1) check (sugar_g >= 0),
    fibre_g         numeric(6, 1) check (fibre_g >= 0),
    alcohol_std     numeric(5, 2) check (alcohol_std >= 0),
    food_item_id    uuid,
    source          text        not null check (source in ('CHAT', 'PHOTO', 'FORM', 'IMPORT', 'BACKFILL',
                                                           'HEALTH_CONNECT', 'WORKOUT')),
    provenance      text        not null check (provenance in ('PRECISE', 'ESTIMATED', 'RECONSTRUCTED')),
    confidence      numeric(3, 2) not null check (confidence between 0 and 1),
    assumptions     text[]      not null default '{}',
    conversation_id uuid,
    deleted_at      timestamptz,
    created_at      timestamptz not null default now(),
    updated_at      timestamptz not null default now()
);
create index food_entry_user_day_idx on food_entry (user_id, occurred_on);

create table activity_entry (
    id               uuid primary key,
    user_id          uuid        not null references app_user (id) on delete cascade,
    occurred_on      date        not null,
    occurred_at      timestamptz,
    type             text        not null check (type ~ '^[a-z][a-z0-9_]{0,39}$'),
    description      text        not null check (length(description) between 1 and 200),
    duration_min     numeric(6, 1) check (duration_min >= 0),
    steps            integer check (steps >= 0),
    distance_km      numeric(7, 3) check (distance_km >= 0),
    active_kcal      numeric(7, 1) check (active_kcal >= 0),
    activity_item_id uuid,
    source           text        not null check (source in ('CHAT', 'PHOTO', 'FORM', 'IMPORT', 'BACKFILL',
                                                            'HEALTH_CONNECT', 'WORKOUT')),
    -- The app and device a synced record came from, where reported (FR-DEV-05).
    source_app       text check (length(source_app) <= 100),
    source_device    text check (length(source_device) <= 100),
    provenance       text        not null check (provenance in ('PRECISE', 'ESTIMATED', 'RECONSTRUCTED')),
    confidence       numeric(3, 2) not null check (confidence between 0 and 1),
    assumptions      text[]      not null default '{}',
    conversation_id  uuid,
    deleted_at       timestamptz,
    created_at       timestamptz not null default now(),
    updated_at       timestamptz not null default now()
);
create index activity_entry_user_day_idx on activity_entry (user_id, occurred_on);

-- Measurements are never estimated (FR-MEAS-03), so they have no provenance or confidence.
create table measurement (
    id                 uuid primary key,
    user_id            uuid        not null references app_user (id) on delete cascade,
    type_id            uuid        not null references measurement_type (id),
    definition_version integer     not null check (definition_version > 0),
    occurred_on        date        not null,
    occurred_at        timestamptz,
    value_num          numeric(10, 3),
    value_num2         numeric(10, 3),
    value_text         text check (length(value_text) <= 2000),
    -- True when value_text holds the value as ciphertext and the numbers are null (SPEC §9.2).
    value_encrypted    boolean     not null default false,
    note               text check (length(note) <= 500),
    source             text        not null check (source in ('CHAT', 'PHOTO', 'FORM', 'IMPORT', 'BACKFILL',
                                                              'HEALTH_CONNECT', 'WORKOUT')),
    source_app         text check (length(source_app) <= 100),
    source_device      text check (length(source_device) <= 100),
    conversation_id    uuid,
    deleted_at         timestamptz,
    created_at         timestamptz not null default now(),
    updated_at         timestamptz not null default now()
);
create index measurement_user_day_idx on measurement (user_id, occurred_on);
create index measurement_type_idx on measurement (type_id, occurred_on);

alter table day enable row level security;
create policy day_own_rows on day
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table changeset enable row level security;
create policy changeset_own_rows on changeset
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table entity_revision enable row level security;
create policy entity_revision_own_rows on entity_revision
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table measurement_type enable row level security;
create policy measurement_type_own_rows on measurement_type
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table measurement_type_version enable row level security;
create policy measurement_type_version_own_rows on measurement_type_version
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table food_entry enable row level security;
create policy food_entry_own_rows on food_entry
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table activity_entry enable row level security;
create policy activity_entry_own_rows on activity_entry
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table measurement enable row level security;
create policy measurement_own_rows on measurement
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

-- Entries are soft-deleted, and revisions are never changed, so the app role can't delete either.
grant select, insert, update on day to ${app_role};
grant select, insert, update on changeset to ${app_role};
grant select, insert on entity_revision to ${app_role};
grant select, insert, update on measurement_type to ${app_role};
grant select, insert on measurement_type_version to ${app_role};
grant select, insert, update on food_entry to ${app_role};
grant select, insert, update on activity_entry to ${app_role};
grant select, insert, update on measurement to ${app_role};
