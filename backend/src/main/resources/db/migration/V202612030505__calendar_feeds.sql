-- Calendar feeds (SPEC FR-SRC-08, D60): an iCal link a person subscribes to, and the dates it brings
-- in as Coming up. An item is never a session (FR-TRN-45). The link is a secret, so it's sealed
-- with the person's data key with the rest of what they wrote or the calendar holds (FR-KEY-01).
create table calendar_feed (
    id                uuid primary key,
    user_id           uuid        not null references app_user (id) on delete cascade,
    -- Sealed: the name the person gave it, the link, and the site's name shown in its place.
    name              bytea       not null,
    url               bytea       not null,
    host              bytea       not null,
    -- One of the person's session categories, or none.
    category_id       uuid        references session_category (id) on delete set null,
    leave_out_repeats boolean     not null default true,
    -- Sealed: words, one per line. Null for none.
    only_words        bytea,
    leave_out_words   bytea,
    status            text        not null check (status in ('OK', 'FAILING')),
    last_read_at      timestamptz,
    -- A reason code only, never the server's answer.
    last_error        text        check (last_error is null or last_error ~ '^[A-Z_]{1,40}$'),
    created_at        timestamptz not null default now(),
    updated_at        timestamptz not null default now()
);

create index calendar_feed_user on calendar_feed (user_id);

alter table calendar_feed enable row level security;
create policy calendar_feed_own_rows on calendar_feed
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

revoke all on calendar_feed from ${app_role};
grant select, insert, update, delete on calendar_feed to ${app_role};

create table coming_up_item (
    id          uuid primary key,
    user_id     uuid        not null references app_user (id) on delete cascade,
    feed_id     uuid        not null references calendar_feed (id) on delete cascade,
    -- A hash of the item's id in the calendar, so reading again updates it rather than adding another.
    uid_hash    text        not null check (uid_hash ~ '^[0-9a-f]{64}$'),
    starts_on   date        not null,
    -- Null for an item that lasts all day.
    starts_at   timestamptz,
    -- Sealed.
    title       bytea       not null,
    hidden      boolean     not null default false,
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now(),
    unique (feed_id, uid_hash)
);

create index coming_up_item_user_day on coming_up_item (user_id, starts_on);

alter table coming_up_item enable row level security;
create policy coming_up_item_own_rows on coming_up_item
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

revoke all on coming_up_item from ${app_role};
grant select, insert, update, delete on coming_up_item to ${app_role};
