-- Accounts, auth, consent, settings and audit (SPEC §8.4, §9.3).
--
-- Runs as the migrator role (relentless_owner), which owns every table. The app role
-- (${app_role}) gets only the privileges granted at the end of this file. Row-level
-- security is switched on in V2.
--
-- Enum-like columns are text with a check constraint, holding the Java enum names.

create table app_user (
    id             uuid primary key,
    email          text        not null,
    password_hash  text        not null,
    status         text        not null check (status in ('ACTIVE', 'DISABLED')),
    preferred_name text,
    timezone       text        not null,
    units          text        not null check (units in ('METRIC', 'IMPERIAL')),
    week_start     text        not null check (week_start in ('MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY',
                                                              'FRIDAY', 'SATURDAY', 'SUNDAY')),
    dob            date,
    sex            text check (sex in ('FEMALE', 'MALE')),
    height_cm      numeric(4, 1) check (height_cm between 50 and 272),
    created_at     timestamptz not null default now(),
    updated_at     timestamptz not null default now(),
    constraint app_user_email_key unique (email),
    constraint app_user_email_is_lowercase check (email = lower(email))
);

-- Invites are system-owned, not user-owned: registration looks one up by its code hash
-- before any user exists. Only the SHA-256 hash of the code is stored.
create table invite (
    id         uuid primary key,
    code_hash  bytea       not null unique,
    created_by uuid references app_user (id) on delete set null,
    expires_at timestamptz not null,
    used_by    uuid unique references app_user (id) on delete set null,
    used_at    timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

-- One row per issued refresh token. Rotation revokes the old row and adds a new one in
-- the same family (one family = one sign-in session). Only the SHA-256 hash is stored.
create table refresh_token (
    id         uuid primary key,
    user_id    uuid        not null references app_user (id) on delete cascade,
    token_hash bytea       not null unique,
    family_id  uuid        not null,
    expires_at timestamptz not null,
    revoked_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);
create index refresh_token_user_idx on refresh_token (user_id);
create index refresh_token_family_idx on refresh_token (family_id);

-- Consent history (FR-ACC-03, §9.4): every grant is a row; withdrawal stamps the row.
create table consent (
    id           uuid primary key,
    user_id      uuid        not null references app_user (id) on delete cascade,
    kind         text        not null check (kind in ('TERMS', 'PRIVACY', 'HEALTH_DATA', 'AI_PROCESSING')),
    version      integer     not null check (version > 0),
    granted_at   timestamptz not null,
    withdrawn_at timestamptz,
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now()
);
create index consent_user_kind_idx on consent (user_id, kind, granted_at desc);

-- A user's overrides of the defaults in settings/defaults.yml. No row means the default.
create table setting (
    id         uuid primary key,
    user_id    uuid        not null references app_user (id) on delete cascade,
    key        text        not null,
    value      jsonb       not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint setting_user_key unique (user_id, key)
);

-- Append-only audit trail (§9.3). user_id is null for system and admin events, and is
-- set to null when the account is deleted, so the record of the deletion survives.
-- The id is assigned by the app: an identity column would make inserts use RETURNING,
-- which row-level security refuses for events the app role may write but not read.
create table audit_event (
    id            uuid primary key,
    user_id       uuid references app_user (id) on delete set null,
    actor         text        not null check (actor in ('USER', 'SYSTEM', 'ADMIN')),
    action        text        not null,
    resource_type text,
    resource_id   text,
    at            timestamptz not null default now()
);
create index audit_event_user_idx on audit_event (user_id, at);

-- Least privilege for the app role. Neon's default privileges grant it full DML on new
-- tables (including Flyway's history table), so start from nothing and grant only what
-- the app uses.
revoke all on all tables in schema app from ${app_role};

grant select, insert, update, delete on app_user to ${app_role};
grant select, insert, update on invite, refresh_token, consent to ${app_role};
grant select, insert, update, delete on setting to ${app_role};
grant select, insert on audit_event to ${app_role};
