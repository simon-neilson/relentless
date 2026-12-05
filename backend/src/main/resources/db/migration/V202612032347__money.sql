-- Money (SPEC §4.25, D57): money accounts, spending categories, transactions and balance readings,
-- and each person's money settings. Every amount, name and description is encrypted with the
-- person's own data key (FR-MON-15, FR-KEY-01): bytea, starting with 0 (not yet encrypted) or 1
-- (encrypted). Only ids, owners, dates, kinds and statuses stay readable. Nothing here names a
-- category, an account kind, a bank or a provider: those are data.

create table money_settings (
    user_id         uuid primary key references app_user (id) on delete cascade,
    -- The person's own switch (FR-MON-01). Off: nothing about money shows or is sent anywhere.
    enabled         boolean     not null default false,
    -- The day the money month starts (FR-MON-10).
    month_start_day smallint    not null default 1 check (month_start_day between 1 and 28),
    -- Coach can see your money (FR-MON-15).
    coach_can_see   boolean     not null default true,
    home_currency   text        not null default 'AUD' check (home_currency ~ '^[A-Z]{3}$'),
    created_at      timestamptz not null default now(),
    updated_at      timestamptz not null default now()
);

create table money_account (
    id                    uuid primary key,
    user_id               uuid        not null references app_user (id) on delete cascade,
    name                  bytea       not null,
    -- The kind's key in money/account-kinds.yml.
    kind                  text        not null check (kind ~ '^[a-z][a-z0-9_]{0,39}$'),
    counts_as_savings     boolean     not null default false,
    -- Kept by hand, such as cash: its records are complete to today (FR-MON-09).
    kept_by_hand          boolean     not null default false,
    -- The last four digits of its number, never the whole number (FR-MON-02).
    last4                 bytea,
    opening_balance_cents bytea,
    opening_on            date,
    -- The last day its records are complete to (FR-MON-09).
    covered_to            date,
    archived_at           timestamptz,
    created_at            timestamptz not null default now(),
    updated_at            timestamptz not null default now()
);
create index money_account_user on money_account (user_id);

create table money_category (
    id          uuid primary key,
    user_id     uuid        not null references app_user (id) on delete cascade,
    parent_id   uuid references money_category (id),
    name        bytea       not null,
    kind        text        not null check (kind in ('SPENDING', 'INCOME', 'TRANSFER', 'SAVINGS')),
    icon        text        not null check (icon ~ '^[a-z][a-z0-9_-]{0,39}$'),
    -- The starter it was copied from, so a later starter file adds only what's new (FR-MON-04).
    starter_key text check (starter_key ~ '^[a-z][a-z0-9_]{0,39}$'),
    position    integer     not null default 0,
    archived_at timestamptz,
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now(),
    unique (user_id, starter_key)
);
create index money_category_user on money_category (user_id);

create table money_transaction (
    id                 uuid primary key,
    user_id            uuid        not null references app_user (id) on delete cascade,
    account_id         uuid        not null references money_account (id),
    occurred_on        date        not null,
    -- Signed, in cents of the home currency: money out is negative (FR-MON-03).
    amount_cents       bytea       not null,
    description_raw    bytea,
    description_clean  bytea,
    category_id        uuid references money_category (id),
    category_confirmed boolean     not null default false,
    note               bytea,
    pending            boolean     not null default false,
    transfer_pair_id   uuid,
    source             text        not null check (source in ('TYPED', 'SAID', 'FILE', 'FEED')),
    -- Its id at the source, so loading it again never makes a duplicate (FR-SRC-03).
    source_id          bytea,
    import_id          uuid,
    deleted_at         timestamptz,
    created_at         timestamptz not null default now(),
    updated_at         timestamptz not null default now()
);
create index money_transaction_user_day on money_transaction (user_id, occurred_on);
create index money_transaction_account on money_transaction (account_id, occurred_on);

create table money_balance (
    id            uuid primary key,
    user_id       uuid        not null references app_user (id) on delete cascade,
    account_id    uuid        not null references money_account (id),
    on_date       date        not null,
    balance_cents bytea       not null,
    source        text        not null check (source in ('STATEMENT', 'FEED', 'TYPED')),
    created_at    timestamptz not null default now(),
    updated_at    timestamptz not null default now()
);
create index money_balance_account on money_balance (account_id, on_date);

alter table money_settings enable row level security;
create policy money_settings_own_rows on money_settings
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table money_account enable row level security;
create policy money_account_own_rows on money_account
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table money_category enable row level security;
create policy money_category_own_rows on money_category
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table money_transaction enable row level security;
create policy money_transaction_own_rows on money_transaction
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table money_balance enable row level security;
create policy money_balance_own_rows on money_balance
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

-- Records are soft-deleted and accounts and categories archived, so Undo can put them back. A balance
-- reading that's undone is removed, since it was never true.
grant select, insert, update on money_settings, money_account, money_category, money_transaction to ${app_role};
grant select, insert, update, delete on money_balance to ${app_role};
