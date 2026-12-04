-- Where the app goes wrong for people (SPEC FR-ADM-15 to FR-ADM-17, D64): problems the phone, the
-- web and the server meet, notes people send from Something's off, and the first time each of the
-- app's functions is used, for the first-run funnel.
--
-- No health data. A problem holds kinds, routes, statuses and code locations, with numbers, quoted
-- text, email addresses and ids stripped (FR-ADM-15). A note's words are sealed with the server's
-- key (ServerSealer) and only the admin console opens them (FR-ADM-16).

-- The same problem from the same person on the same day is one row with a count.
create table problem_report (
    id          uuid primary key default gen_random_uuid(),
    user_id     uuid        not null references app_user (id) on delete cascade,
    -- The person's own calendar day when it was first reported that day.
    day         date        not null,
    -- Which problem this is: the same kind, client, screen, detail and top code location.
    fingerprint text        not null check (fingerprint ~ '^[0-9a-f]{32}$'),
    kind        text        not null check (kind in
                                            ('crash', 'request', 'shown', 'log_failed', 'log_retry', 'stuck', 'server')),
    client      text        not null check (client in ('android', 'ios', 'web', 'other', 'server')),
    build       text        not null default '' check (length(build) <= 64),
    screen      text        not null default '' check (length(screen) <= 120),
    detail      text        not null default '' check (length(detail) <= 300),
    stack       text        not null default '' check (length(stack) <= 4000),
    count       integer     not null default 1 check (count > 0),
    first_at    timestamptz not null default now(),
    last_at     timestamptz not null default now(),
    unique (user_id, day, fingerprint)
);
create index problem_report_last_at_idx on problem_report (last_at);

alter table problem_report enable row level security;
create policy problem_report_own_rows on problem_report
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

revoke all on problem_report from ${app_role};
grant select, insert, update on problem_report to ${app_role};

-- A note sent from Something's off. Kept until the account goes.
create table feedback_note (
    id      uuid primary key default gen_random_uuid(),
    user_id uuid        not null references app_user (id) on delete cascade,
    at      timestamptz not null default now(),
    client  text        not null check (client in ('android', 'ios', 'web', 'other')),
    build   text        not null default '' check (length(build) <= 64),
    screen  text        not null default '' check (length(screen) <= 120),
    -- What happened, in their words, sealed with the server's key; null when they wrote nothing.
    words   bytea
);
create index feedback_note_at_idx on feedback_note (at);

alter table feedback_note enable row level security;
create policy feedback_note_own_rows on feedback_note
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

revoke all on feedback_note from ${app_role};
grant select, insert on feedback_note to ${app_role};

-- The first time a person used each of the app's functions (FR-ADM-04), and their first goal
-- check (FR-ADM-05). One row per person and step, never changed.
create table first_use (
    user_id uuid        not null references app_user (id) on delete cascade,
    step    text        not null check (step ~ '^[a-z][a-z0-9_]{0,39}$'),
    at      timestamptz not null default now(),
    primary key (user_id, step)
);

alter table first_use enable row level security;
create policy first_use_own_rows on first_use
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

revoke all on first_use from ${app_role};
grant select, insert on first_use to ${app_role};

-- Problems last seen in [p_from, p_to), newest first, by label: nothing that says who but the label.
create function admin_problems(p_from timestamptz, p_to timestamptz)
    returns table (
        member_no bigint,
        is_caller boolean,
        is_demo   boolean,
        day       date,
        kind      text,
        client    text,
        build     text,
        screen    text,
        detail    text,
        stack     text,
        count     integer,
        first_at  timestamptz,
        last_at   timestamptz
    )
    language plpgsql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
begin
    perform admin_require_caller();
    return query
        select u.member_no, u.id = current_app_user_id(), u.demo, p.day, p.kind, p.client, p.build,
               p.screen, p.detail, p.stack, p.count, p.first_at, p.last_at
        from problem_report p
                 join app_user u on u.id = p.user_id
        where p.last_at >= p_from
          and p.last_at < p_to
        order by p.last_at desc
        limit 500;
end
$$;

revoke all on function admin_problems(timestamptz, timestamptz) from public;
grant execute on function admin_problems(timestamptz, timestamptz) to ${app_role};

-- Problems are kept 90 days (FR-ADM-15). Run when the console opens its Problems page.
create function admin_purge_problems() returns integer
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
declare
    n integer;
begin
    perform admin_require_caller();
    delete from problem_report where last_at < now() - interval '90 days';
    get diagnostics n = row_count;
    return n;
end
$$;

revoke all on function admin_purge_problems() from public;
grant execute on function admin_purge_problems() to ${app_role};

-- Notes sent in [p_from, p_to), newest first. The owner's id comes back only so the server can open
-- the sealed words, which are bound to it; the API never returns it.
create function admin_notes(p_from timestamptz, p_to timestamptz)
    returns table (
        user_id   uuid,
        member_no bigint,
        is_caller boolean,
        is_demo   boolean,
        at        timestamptz,
        client    text,
        build     text,
        screen    text,
        words     bytea
    )
    language plpgsql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
begin
    perform admin_require_caller();
    return query
        select n.user_id, u.member_no, u.id = current_app_user_id(), u.demo, n.at, n.client, n.build,
               n.screen, n.words
        from feedback_note n
                 join app_user u on u.id = n.user_id
        where n.at >= p_from
          and n.at < p_to
        order by n.at desc
        limit 200;
end
$$;

revoke all on function admin_notes(timestamptz, timestamptz) from public;
grant execute on function admin_notes(timestamptz, timestamptz) to ${app_role};

-- Each person's first run (FR-ADM-17): minutes from joining to each first, null if not yet. Device
-- data and goal checks are known only from when first_use began, so people who joined before it
-- say so (before_recording) rather than showing those steps as never done.
create function admin_first_run()
    returns table (
        member_no        bigint,
        is_caller        boolean,
        joined_on        date,
        before_recording boolean,
        consent_minutes  bigint,
        device_minutes   bigint,
        goal_set_minutes bigint,
        goal_seen_minutes bigint,
        logged_minutes   bigint,
        returned_days    integer
    )
    language plpgsql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
declare
    v_since timestamptz := coalesce(
            (select min(h.installed_on)::timestamptz
             from flyway_schema_history h
             where h.script like '%problem_reports%'),
            now());
begin
    perform admin_require_caller();
    return query
        with base as (
            select u.id, u.member_no, u.id = current_app_user_id() as is_caller, u.created_at, u.timezone,
                   (u.created_at at time zone u.timezone)::date as joined_on
            from app_user u
            where not u.demo
        )
        select b.member_no,
               b.is_caller,
               b.joined_on,
               b.created_at < v_since,
               (select floor(extract(epoch from min(c.granted_at) - b.created_at) / 60)::bigint
                from consent c where c.user_id = b.id),
               (select floor(extract(epoch from f.at - b.created_at) / 60)::bigint
                from first_use f where f.user_id = b.id and f.step = 'device_data'),
               (select floor(extract(epoch from min(t.created_at) - b.created_at) / 60)::bigint
                from derived_target t where t.user_id = b.id and t.status in ('CONFIRMED', 'RETIRED')),
               (select floor(extract(epoch from f.at - b.created_at) / 60)::bigint
                from first_use f where f.user_id = b.id and f.step = 'goal_check'),
               (select floor(extract(epoch from min(ch.created_at) - b.created_at) / 60)::bigint
                from changeset ch where ch.user_id = b.id and ch.origin <> 'SYNC'),
               (select (min(d.day) - b.joined_on)::integer
                from usage_day d where d.user_id = b.id and d.active and d.day > b.joined_on)
        from base b
        order by b.member_no;
end
$$;

revoke all on function admin_first_run() from public;
grant execute on function admin_first_run() to ${app_role};

-- Demo accounts don't copy problems, notes or first uses: they belong to whoever used the demo then.
create or replace function demo_copy_account(p_from uuid, p_shift_days integer) returns uuid
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
declare
    skipped constant text[] := array [
        'refresh_token', 'usage_ledger', 'usage_day', 'audit_event', 'admin_grant', 'data_key_copy',
        'own_ai_connection', 'source_connection', 'body_photo', 'body_photo_analysis',
        'body_photo_pending', 'context_upload', 'import_job', 'problem_report', 'feedback_note', 'first_use'];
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
