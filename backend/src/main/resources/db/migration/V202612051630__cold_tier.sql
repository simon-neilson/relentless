-- The cold tier (SPEC §9.5, D68). Large sealed values past their age move, still encrypted with
-- the person's own data key, into packs in a Cloud Storage bucket; the row keeps a pointer (format
-- byte 3, then the pack, offset and length). The server moves ciphertext only and never needs a
-- key to do it.

-- Each pack the app has written: whose it is and which column its values came from. A pack no row
-- points to any more is removed from the bucket some weeks later, once no backup can need it.
create table cold_pack (
    id              uuid primary key,
    user_id         uuid        not null references app_user (id) on delete cascade,
    source          text        not null check (source ~ '^[a-z_]+\.[a-z_]+$'),
    bytes           integer     not null check (bytes > 0),
    value_count     integer     not null check (value_count > 0),
    created_at      timestamptz not null default now(),
    unreferenced_at timestamptz
);
create index cold_pack_user_idx on cold_pack (user_id);

alter table cold_pack enable row level security;
create policy cold_pack_own_rows on cold_pack
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());
grant select, insert, update, delete on cold_pack to ${app_role};

-- The days the nightly move has started, so one server instance does it once a day. Holds no
-- one's data.
create table cold_sweep_day (
    day        date primary key,
    started_at timestamptz not null default now()
);
alter table cold_sweep_day enable row level security;
create policy cold_sweep_day_shared on cold_sweep_day using (true) with check (true);
grant select, insert on cold_sweep_day to ${app_role};

-- Every account, for the move to go through one at a time. Ids only, like the sign-in lookups.
create function cold_accounts() returns setof uuid
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select id from app_user order by id
$$;

revoke all on function cold_accounts() from public;
grant execute on function cold_accounts() to ${app_role};
