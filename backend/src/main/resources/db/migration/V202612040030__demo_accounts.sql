-- Demo accounts (SPEC FR-ACC-12, D58): shared accounts full of made-up data that anyone can open
-- from the sign-in screen with one tap, with no password and no Google account.
--
-- Each demo profile (a made-up person) has two accounts. Its live account is the one people sign in
-- to, and keeps what they change. Its baseline account is a copy nobody signs in to, which Reset
-- puts back. Both are app_user rows marked demo. Demo accounts hold made-up data only: they can't
-- sync a phone, link Google or bring a key (the API refuses), so nothing real reaches them.

alter table app_user
    add column demo boolean not null default false,
    drop constraint app_user_has_a_sign_in,
    add constraint app_user_has_a_sign_in
        check (password_hash is not null or google_subject is not null or apple_subject is not null or demo),
    add constraint app_user_demo_has_no_sign_in
        check (not demo or (password_hash is null and google_subject is null and apple_subject is null));

-- The demo profiles people choose from. Not anyone's data: every caller may read them, and only the
-- demo service writes them, so row-level security lets the app role through.
create table demo_profile
(
    id               uuid primary key,
    -- The made-up person file it was built from (resources/demo/personas), or null for a copy made
    -- with Save as.
    persona          text check (persona ~ '^[a-z][a-z0-9_]{0,39}$'),
    name             text        not null check (length(name) between 1 and 60),
    summary          text        not null check (length(summary) <= 200),
    position         integer     not null,
    live_user_id     uuid references app_user (id) on delete set null,
    baseline_user_id uuid references app_user (id) on delete set null,
    -- The made-up person whose simulated watch, phone and scale keep feeding the live account. A
    -- copy made with Save as is fed as the profile it came from was.
    feed             text check (feed ~ '^[a-z][a-z0-9_]{0,39}$'),
    -- How far each account's data runs. Opening a demo fills in what its sources would have sent
    -- since, and a demo left for days is first moved forward, so its last day is yesterday.
    live_fed_until     timestamptz,
    baseline_fed_until timestamptz,
    -- The day each account was built on, moved forward with it: its trends end there, and its
    -- sources hold steady after.
    live_origin      date,
    baseline_origin  date,
    -- The timezone its accounts were built in, which decides what "today" is for it.
    timezone         text,
    -- A built-in profile that was deleted stays deleted, rather than being made again.
    deleted_at       timestamptz,
    created_at       timestamptz not null default now(),
    updated_at       timestamptz not null default now()
);

create unique index demo_profile_persona_key on demo_profile (persona) where persona is not null;

alter table demo_profile enable row level security;
create policy demo_profile_shared on demo_profile using (true) with check (true);
grant select, insert, update, delete on demo_profile to ${app_role};

-- The data key every demo account shares, wrapped like any account's (KMS in production). A value
-- sealed in one demo account opens in another, so an account can be copied row by row.
create table demo_keyring
(
    id          smallint primary key check (id = 1),
    wrapped_key bytea       not null,
    wrapped_by  text        not null,
    created_at  timestamptz not null default now()
);

alter table demo_keyring enable row level security;
create policy demo_keyring_shared on demo_keyring using (true) with check (true);
grant select, insert on demo_keyring to ${app_role};

-- Whether an account is a demo one; null when there's no such account. Like the other auth_
-- lookups, it runs before row-level security knows who is asking.
create function auth_user_is_demo(p_user_id uuid) returns boolean
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select demo from app_user where id = p_user_id
$$;

-- The account a sign-in session belongs to while it's active, else null. A demo profile's live
-- account is replaced when its data moves forward, and its sessions move with it, so an access
-- token names the right account only if the session still belongs to it.
create function auth_session_user(p_family_id uuid) returns uuid
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select user_id from refresh_token where family_id = p_family_id and revoked_at is null limit 1
$$;

-- What every demo account together has spent on AI since a time, in A$, for the demo AI cap.
create function demo_ai_spend_since(p_from timestamptz) returns numeric
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select coalesce(sum(e.est_cost_aud), 0)
from usage_ledger e
         join app_user u on u.id = e.user_id
where u.demo
  and e.at >= p_from
$$;

-- Replaces each id in a value with its copy's, for ids kept inside text and JSON.
create function demo_remap(p_value text) returns text
    language plpgsql
    stable
    set search_path = app, pg_temp
as
$$
declare
    found text[];
    result text := p_value;
    copy uuid;
begin
    if p_value is null or p_value !~ '[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}' then
        return p_value;
    end if;
    for found in select regexp_matches(p_value, '[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}', 'g')
        loop
            select new_id into copy from pg_temp.demo_id_map where old_id = found[1]::uuid;
            if copy is not null then
                result := replace(result, found[1], copy::text);
            end if;
        end loop;
    return result;
end
$$;

-- Copies one demo account into a new demo account, row by row, and returns the new account's id.
-- Every table with a user_id is copied except those listed below; a table added later is copied
-- too, with no change here. Each row gets a new id, and every id that pointed at a copied row,
-- whether a foreign key, a plain uuid column or an id inside text or JSON, points at its copy.
-- Every date and time moves forward by p_shift_days.
--
-- Not copied: sign-in sessions and AI usage (they move with demo_move_sessions instead), the audit
-- trail, admin rights, keys, connections to outside services, photos and uploaded files.
create function demo_copy_account(p_from uuid, p_shift_days integer) returns uuid
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
declare
    skipped constant text[] := array [
        'refresh_token', 'usage_ledger', 'usage_day', 'audit_event', 'admin_grant', 'data_key_copy',
        'own_ai_connection', 'source_connection', 'body_photo', 'body_photo_analysis',
        'body_photo_pending', 'context_upload', 'import_job'];
    new_user  uuid := gen_random_uuid();
    tables    text[];
    done      text[] := array []::text[];
    progress  boolean;
    t         text;
    cols      text;
    exprs     text;
    sets      text;
    joins     text;
    col       record;
    n         integer;
begin
    if not coalesce((select demo from app_user where id = p_from), false) then
        raise exception 'Only a demo account can be copied';
    end if;

    create temporary table if not exists demo_id_map
    (
        old_id uuid primary key,
        new_id uuid not null
    ) on commit drop;
    truncate demo_id_map;
    insert into demo_id_map values (p_from, new_user);

    -- The account itself: the profile, a made-up address, and no way to sign in but the demo.
    select string_agg(quote_ident(a.attname), ', ' order by a.attnum),
           string_agg(case a.attname
                          when 'id' then quote_literal(new_user) || '::uuid'
                          when 'email' then quote_literal('demo-' || new_user || '@demo.invalid')
                          when 'demo' then 'true'
                          when 'password_hash' then 'null'
                          when 'google_subject' then 'null'
                          when 'apple_subject' then 'null'
                          when 'apple_refresh_token' then 'null'
                          when 'dob' then 'dob'
                          else case format_type(a.atttypid, null)
                                   when 'timestamp with time zone' then quote_ident(a.attname) ||
                                                                        ' + make_interval(days => ' || p_shift_days || ')'
                                   else quote_ident(a.attname) end
                          end, ', ' order by a.attnum)
    into cols, exprs
    from pg_attribute a
    where a.attrelid = 'app.app_user'::regclass
      and a.attnum > 0
      and not a.attisdropped
      and a.attname <> 'member_no';
    execute format('insert into app.app_user (%s) select %s from app.app_user where id = $1', cols, exprs) using p_from;

    -- The tables to copy.
    select array_agg(c.relname::text order by c.relname)
    into tables
    from pg_class c
             join pg_namespace s on s.oid = c.relnamespace
    where s.nspname = 'app'
      and c.relkind = 'r'
      and c.relname <> 'app_user'
      and c.relname <> all (skipped)
      and exists (select 1
                  from pg_attribute a
                  where a.attrelid = c.oid
                    and a.attname = 'user_id'
                    and not a.attisdropped);

    -- A new id for every row that has one.
    foreach t in array tables
        loop
            if exists (select 1
                       from pg_attribute a
                       where a.attrelid = ('app.' || t)::regclass
                         and a.attname = 'id'
                         and a.atttypid = 'uuid'::regtype
                         and not a.attisdropped) then
                execute format('insert into demo_id_map select id, gen_random_uuid() from app.%I where user_id = $1', t)
                    using p_from;
            end if;
        end loop;

    -- Copy each table once every table it needs (by a foreign key that can't be empty) is copied. A
    -- foreign key that can be empty is left empty at first and filled in at the end, so rows that
    -- point at each other, or at their own table, still copy.
    loop
        progress := false;
        foreach t in array tables
            loop
                continue when t = any (done);
                continue when exists (select 1
                                      from pg_constraint f
                                               join pg_attribute a on a.attrelid = f.conrelid and a.attnum = f.conkey[1]
                                      where f.contype = 'f'
                                        and f.conrelid = ('app.' || t)::regclass
                                        and f.confrelid <> ('app.' || t)::regclass
                                        and f.confrelid <> 'app.app_user'::regclass
                                        and a.attnotnull
                                        and (select relname::text from pg_class where oid = f.confrelid) = any (tables)
                                        and not (select relname::text from pg_class where oid = f.confrelid) = any (done));

                select string_agg(quote_ident(a.attname), ', ' order by a.attnum),
                       string_agg(case
                                      when a.attname = 'user_id' then quote_literal(new_user) || '::uuid'
                                      when not a.attnotnull and exists (select 1
                                                                        from pg_constraint f
                                                                        where f.contype = 'f'
                                                                          and f.conrelid = a.attrelid
                                                                          and f.conkey = array [a.attnum]
                                                                          and f.confrelid <> 'app.app_user'::regclass)
                                          then 'null'
                                      when a.atttypid = 'uuid'::regtype
                                          then format('coalesce((select new_id from demo_id_map where old_id = %1$I), %1$I)',
                                                      a.attname)
                                      when a.atttypid = 'date'::regtype then format('%I + %s', a.attname, p_shift_days)
                                      when a.atttypid in ('timestamptz'::regtype, 'timestamp'::regtype)
                                          then format('%I + make_interval(days => %s)', a.attname, p_shift_days)
                                      when a.atttypid = 'jsonb'::regtype then format('app.demo_remap(%I::text)::jsonb', a.attname)
                                      when a.atttypid = 'text'::regtype then format('app.demo_remap(%I)', a.attname)
                                      else quote_ident(a.attname)
                                      end, ', ' order by a.attnum)
                into cols, exprs
                from pg_attribute a
                where a.attrelid = ('app.' || t)::regclass
                  and a.attnum > 0
                  and not a.attisdropped
                  and a.attgenerated = '';
                execute format('insert into app.%I (%s) select %s from app.%I where user_id = $1', t, cols, exprs, t)
                    using p_from;
                done := done || t;
                progress := true;
            end loop;
        exit when array_length(done, 1) = array_length(tables, 1);
        if not progress then
            raise exception 'Demo copy: the tables left need each other: %', array_to_string(tables, ', ');
        end if;
    end loop;

    -- Fill in the foreign keys left empty, now every row they point at is there.
    foreach t in array tables
        loop
            sets := null;
            joins := '';
            n := 0;
            for col in select a.attname, (select relname::text from pg_class where oid = f.confrelid) as target
                       from pg_attribute a
                                join pg_constraint f on f.conrelid = a.attrelid and f.conkey = array [a.attnum]
                       where f.contype = 'f'
                         and a.attrelid = ('app.' || t)::regclass
                         and not a.attnotnull
                         and f.confrelid <> 'app.app_user'::regclass
                loop
                    n := n + 1;
                    if col.target = any (tables) then
                        sets := concat_ws(', ', sets, format('%I = m%s.new_id', col.attname, n));
                        joins := joins || format(' left join demo_id_map m%s on m%s.old_id = s.%I', n, n, col.attname);
                    end if;
                end loop;
            if sets is not null then
                execute format(
                        'update app.%1$I d set %2$s from app.%1$I s join demo_id_map k on k.old_id = s.id %3$s'
                            || ' where s.user_id = $1 and d.id = k.new_id',
                        t, sets, joins) using p_from;
            end if;
        end loop;

    return new_user;
end
$$;

-- Moves a demo account's sign-in sessions and AI use to another demo account, so the people signed
-- in to a demo stay signed in when its data moves forward or is reset.
create function demo_move_sessions(p_from uuid, p_to uuid) returns void
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    if (select count(*) from app_user where id in (p_from, p_to) and demo) <> 2 then
        raise exception 'Sessions move only between demo accounts';
    end if;
    update refresh_token set user_id = p_to where user_id = p_from;
    update usage_ledger set user_id = p_to where user_id = p_from;
    update usage_day set user_id = p_to where user_id = p_from;
end
$$;

-- Deletes a demo account and everything in it. Only ever a demo account.
create function demo_delete_account(p_user_id uuid) returns boolean
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    delete from app_user where id = p_user_id and demo;
    return found;
end
$$;

revoke all on function auth_user_is_demo(uuid) from public;
revoke all on function auth_session_user(uuid) from public;
revoke all on function demo_ai_spend_since(timestamptz) from public;
revoke all on function demo_remap(text) from public;
revoke all on function demo_copy_account(uuid, integer) from public;
revoke all on function demo_move_sessions(uuid, uuid) from public;
revoke all on function demo_delete_account(uuid) from public;
grant execute on function auth_user_is_demo(uuid) to ${app_role};
grant execute on function auth_session_user(uuid) to ${app_role};
grant execute on function demo_ai_spend_since(timestamptz) to ${app_role};
grant execute on function demo_copy_account(uuid, integer) to ${app_role};
grant execute on function demo_move_sessions(uuid, uuid) to ${app_role};
grant execute on function demo_delete_account(uuid) to ${app_role};
