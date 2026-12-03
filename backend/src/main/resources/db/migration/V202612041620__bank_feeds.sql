-- Bank feeds (SPEC FR-MON-17, FR-MON-18): a connection to a feed provider, and which money account
-- each of its shared accounts feeds. The provider's references for the person and their accounts, and
-- where each account's records were fetched to, are encrypted with the person's key. No bank password,
-- and no token of the bank's, is ever held: the provider holds the CDR consent. Nothing here names a
-- bank or a provider; the provider is the key of the adapter that made the connection.

create table bank_feed_connection (
    id                 uuid primary key,
    user_id            uuid        not null references app_user (id) on delete cascade,
    provider           text        not null check (provider ~ '^[a-z][a-z0-9_]{0,39}$'),
    -- The provider's reference for the person, once they've consented.
    provider_user_ref  bytea,
    -- A one-off check that the consent coming back is the one this connection started.
    state              bytea,
    status             text        not null check (status in ('PENDING', 'ACTIVE', 'ENDED', 'FAILED')),
    consent_expires_on date,
    last_synced_at     timestamptz,
    created_at         timestamptz not null default now(),
    updated_at         timestamptz not null default now()
);
create index bank_feed_connection_user on bank_feed_connection (user_id);

create table bank_feed_account (
    id                   uuid primary key,
    user_id              uuid        not null references app_user (id) on delete cascade,
    connection_id        uuid        not null references bank_feed_connection (id) on delete cascade,
    provider_account_ref bytea       not null,
    account_id           uuid        not null references money_account (id),
    -- Where the account's posted records were fetched to, in the provider's own terms.
    cursor               bytea,
    created_at           timestamptz not null default now(),
    updated_at           timestamptz not null default now()
);
create index bank_feed_account_connection on bank_feed_account (connection_id);

alter table bank_feed_connection enable row level security;
create policy bank_feed_connection_own_rows on bank_feed_connection
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table bank_feed_account enable row level security;
create policy bank_feed_account_own_rows on bank_feed_account
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

-- A connection is ended, never deleted, so Connection health can say when it stopped; its accounts go
-- when it's disconnected.
grant select, insert, update on bank_feed_connection to ${app_role};
grant select, insert, update, delete on bank_feed_account to ${app_role};
