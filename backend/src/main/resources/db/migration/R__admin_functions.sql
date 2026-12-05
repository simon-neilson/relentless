-- The admin console's reads across accounts, and who may use them (SPEC §4.22).
--
-- A repeatable migration: Flyway runs it again whenever this file changes, after every versioned
-- migration. Each function here has its one current definition, so change it here, in place. See
-- "Database functions" in backend/README.md for the rules.

-- The operator's commands (backend README, "The admin role"). Run as the owner; the app role can't
-- execute them.
create or replace function grant_admin(p_email text) returns text
    language plpgsql
    security invoker
    set search_path = app, pg_temp
as
$$
declare
    v_user uuid;
    v_member bigint;
begin
    select id, member_no into v_user, v_member from app_user where lower(email) = lower(p_email);
    if v_user is null then
        raise exception 'No account has that email';
    end if;
    insert into admin_grant (user_id) values (v_user) on conflict (user_id) do nothing;
    insert into audit_event (id, user_id, actor, action, resource_type, resource_id, at)
    values (gen_random_uuid(), v_user, 'ADMIN', 'ADMIN_GRANTED', 'admin_grant', v_user::text, now());
    return 'Member ' || v_member || ' is now an admin';
end
$$;
revoke all on function grant_admin(text) from public;

create or replace function revoke_admin(p_email text) returns text
    language plpgsql
    security invoker
    set search_path = app, pg_temp
as
$$
declare
    v_user uuid;
    v_member bigint;
begin
    select id, member_no into v_user, v_member from app_user where lower(email) = lower(p_email);
    if v_user is null then
        raise exception 'No account has that email';
    end if;
    delete from admin_grant where user_id = v_user;
    insert into audit_event (id, user_id, actor, action, resource_type, resource_id, at)
    values (gen_random_uuid(), v_user, 'ADMIN', 'ADMIN_REVOKED', 'admin_grant', v_user::text, now());
    return 'Member ' || v_member || ' is no longer an admin';
end
$$;
revoke all on function revoke_admin(text) from public;

-- Fails unless the account bound to this transaction (RowLevelSecurity.bindUser) holds the role.
-- Every admin_* function calls it first, so the database refuses a non-admin even if the API's own
-- check were missing.
create or replace function admin_require_caller() returns void
    language plpgsql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
begin
    if current_app_user_id() is null
        or not exists (select 1 from admin_grant where user_id = current_app_user_id()) then
        raise exception 'Not an admin' using errcode = '42501';
    end if;
end
$$;
revoke all on function admin_require_caller() from public;

create or replace function admin_ai_calls(p_from timestamptz, p_to timestamptz)
    returns table (
        member_no          bigint,
        is_caller          boolean,
        day                date,
        function           text,
        task               text,
        model              text,
        input_tokens       bigint,
        output_tokens      bigint,
        cache_read_tokens  bigint,
        cache_write_tokens bigint,
        cost_aud           numeric,
        latency_ms         bigint,
        escalated          boolean,
        refused            boolean,
        estimates_reused   integer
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
        select u.member_no,
               u.id = current_app_user_id(),
               (e.at at time zone u.timezone)::date,
               e.function,
               e.task,
               e.model,
               e.input_tokens,
               e.output_tokens,
               e.cache_read_tokens,
               e.cache_write_tokens,
               e.est_cost_aud,
               e.latency_ms,
               e.escalated,
               coalesce(e.stop_reason = 'refusal', false),
               e.estimates_reused
        from usage_ledger e
                 join app_user u on u.id = e.user_id
        where not u.demo
          and e.at >= p_from
          and e.at < p_to;
end
$$;
revoke all on function admin_ai_calls(timestamptz, timestamptz) from public;
grant execute on function admin_ai_calls(timestamptz, timestamptz) to ${app_role};

create or replace function admin_usage_days(p_from date, p_to date)
    returns table (
        member_no bigint,
        is_caller boolean,
        day       date,
        function  text,
        client    text,
        active    boolean,
        requests  bigint,
        source    text,
        had_goal  boolean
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
        with counted as (
            select d.user_id, d.day, d.function, d.client, d.active, d.requests::bigint as requests,
                   'counted'::text as source
            from usage_day d
            where d.day between p_from and p_to
        ),
        first_counted as (
            select d.user_id, min(d.day) as first_day from usage_day d group by d.user_id
        ),
        saved as (
            select x.user_id, x.day, null::text as function, 'other'::text as client, true as active,
                   count(*)::bigint as requests, 'saved_changes'::text as source
            from (
                select c.user_id, (c.created_at at time zone u.timezone)::date as day
                from changeset c
                         join app_user u on u.id = c.user_id
                where c.origin <> 'SYNC'
                union all
                select e.user_id, (e.at at time zone u.timezone)::date
                from usage_ledger e
                         join app_user u on u.id = e.user_id
            ) x
                     left join first_counted f on f.user_id = x.user_id
            where x.day between p_from and p_to
              and (f.first_day is null or x.day < f.first_day)
            group by x.user_id, x.day
        ),
        rows as (
            select * from counted
            union all
            select * from saved
        )
        select u.member_no,
               u.id = current_app_user_id(),
               r.day,
               r.function,
               r.client,
               r.active,
               r.requests,
               r.source,
               exists (select 1
                       from derived_target t
                       where t.user_id = r.user_id
                         and t.status in ('CONFIRMED', 'RETIRED')
                         and (t.created_at at time zone u.timezone)::date <= r.day
                         and (t.status = 'CONFIRMED' or (t.updated_at at time zone u.timezone)::date >= r.day)
                         and (t.valid_to is null or t.valid_to >= r.day))
        from rows r
                 join app_user u on u.id = r.user_id
        where not u.demo;
end
$$;
revoke all on function admin_usage_days(date, date) from public;
grant execute on function admin_usage_days(date, date) to ${app_role};

-- Demo accounts (SPEC FR-ACC-12) are made-up people, so the admin console leaves them out of its
-- people, engagement, retention and AI figures (FR-ADM-14). What their AI costs is still real
-- money, so admin_demo_ai gives it as one total.
create or replace function admin_people()
    returns table (
        member_no        bigint,
        is_caller        boolean,
        joined_on        date,
        budget_aud       numeric,
        ai_month_aud     numeric,
        own_ai_provider  text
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
        select u.member_no,
               u.id = current_app_user_id(),
               (u.created_at at time zone u.timezone)::date,
               (select (s.value #>> '{}')::numeric
                from setting s
                where s.user_id = u.id
                  and s.key = 'ai.monthlyBudgetAud'),
               coalesce((select sum(e.est_cost_aud)
                         from usage_ledger e
                         where e.user_id = u.id
                           and e.at >= (date_trunc('month', now() at time zone u.timezone) at time zone u.timezone)),
                        0),
               (select c.provider from own_ai_connection c where c.user_id = u.id)
        from app_user u
        where not u.demo;
end
$$;
revoke all on function admin_people() from public;
grant execute on function admin_people() to ${app_role};

-- The demo accounts' AI use in [p_from, p_to), as one figure: calls and cost, no one's label.
create or replace function admin_demo_ai(p_from timestamptz, p_to timestamptz)
    returns table (
        calls    bigint,
        cost_aud numeric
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
        select count(*)::bigint, coalesce(sum(e.est_cost_aud), 0)
        from usage_ledger e
                 join app_user u on u.id = e.user_id
        where u.demo
          and e.at >= p_from
          and e.at < p_to;
end
$$;
revoke all on function admin_demo_ai(timestamptz, timestamptz) from public;
grant execute on function admin_demo_ai(timestamptz, timestamptz) to ${app_role};

-- Problems are kept 90 days (FR-ADM-15). Run when the console opens its Problems page.
create or replace function admin_purge_problems() returns integer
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

-- Each person's first run (FR-ADM-17): minutes from joining to each first, null if not yet. Device
-- data and goal checks are known only from when first_use began, so people who joined before it
-- say so (before_recording) rather than showing those steps as never done.
create or replace function admin_first_run()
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

-- One screenshot, sealed, while it's kept. The owner's id comes back only to open it.
create or replace function admin_note_screenshot(p_ref text)
    returns table (
        user_id    uuid,
        screenshot bytea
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
        select n.user_id, n.screenshot
        from feedback_note n
        where n.screenshot_ref = p_ref
          and n.screenshot is not null
          and n.at >= now() - interval '30 days';
end
$$;
revoke all on function admin_note_screenshot(text) from public;
grant execute on function admin_note_screenshot(text) to ${app_role};

create or replace function admin_problems(p_from timestamptz, p_to timestamptz)
    returns table (
        member_no  bigint,
        is_caller  boolean,
        is_demo    boolean,
        day        date,
        kind       text,
        client     text,
        build      text,
        screen     text,
        detail     text,
        stack      text,
        count      integer,
        first_at   timestamptz,
        last_at    timestamptz,
        actionable boolean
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
               p.screen, p.detail, p.stack, p.count, p.first_at, p.last_at, feedback_actionable(u.id)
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

create or replace function admin_notes(p_from timestamptz, p_to timestamptz)
    returns table (
        user_id        uuid,
        member_no      bigint,
        is_caller      boolean,
        is_demo        boolean,
        at             timestamptz,
        client         text,
        build          text,
        screen         text,
        words          bytea,
        screenshot_ref text,
        actionable     boolean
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
               n.screen, n.words,
               case when n.screenshot is not null and n.at >= now() - interval '30 days'
                        then n.screenshot_ref end,
               feedback_actionable(u.id)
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

create or replace function grant_feedback_actioner(p_email text) returns text
    language plpgsql
    security invoker
    set search_path = app, pg_temp
as
$$
declare
    v_user   uuid;
    v_member bigint;
begin
    select id, member_no into v_user, v_member from app_user where lower(email) = lower(p_email);
    if v_user is null then
        raise exception 'No account has that email';
    end if;
    insert into feedback_actioner (user_id) values (v_user) on conflict (user_id) do nothing;
    insert into audit_event (id, user_id, actor, action, resource_type, resource_id, at)
    values (gen_random_uuid(), v_user, 'ADMIN', 'FEEDBACK_ACTIONER_GRANTED', 'feedback_actioner', v_user::text,
            now());
    return 'Member ' || v_member || '''s reports are now actioned without asking';
end
$$;
revoke all on function grant_feedback_actioner(text) from public;

create or replace function revoke_feedback_actioner(p_email text) returns text
    language plpgsql
    security invoker
    set search_path = app, pg_temp
as
$$
declare
    v_user   uuid;
    v_member bigint;
begin
    select id, member_no into v_user, v_member from app_user where lower(email) = lower(p_email);
    if v_user is null then
        raise exception 'No account has that email';
    end if;
    delete from feedback_actioner where user_id = v_user;
    insert into audit_event (id, user_id, actor, action, resource_type, resource_id, at)
    values (gen_random_uuid(), v_user, 'ADMIN', 'FEEDBACK_ACTIONER_REVOKED', 'feedback_actioner', v_user::text,
            now());
    return 'Member ' || v_member || '''s reports now wait for approval';
end
$$;
revoke all on function revoke_feedback_actioner(text) from public;

-- Whether a person's reports may be actioned without asking: an admin, or someone given the
-- permission. Never a demo account, which anyone may be using.
create or replace function feedback_actionable(p_user uuid) returns boolean
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select not coalesce((select demo from app_user where id = p_user), true)
           and (exists (select 1 from admin_grant where user_id = p_user)
        or exists (select 1 from feedback_actioner where user_id = p_user))
$$;
revoke all on function feedback_actionable(uuid) from public;

-- The accounts whose waiting values the server can encrypt without the person (SPEC FR-KEY-14):
-- those in Standard custody, which have a KMS copy of their data key. At start, SealingBackfill
-- encrypts their values, so someone who doesn't come back isn't left waiting. Private accounts
-- encrypt everything before they go Private. It returns ids only, like the sign-in lookups.
create or replace function sealing_standard_accounts() returns setof uuid
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select user_id from data_key_copy where kind = 'KMS' order by user_id
$$;
revoke all on function sealing_standard_accounts() from public;
grant execute on function sealing_standard_accounts() to ${app_role};

-- Every account, for the move to go through one at a time. Ids only, like the sign-in lookups.
create or replace function cold_accounts() returns setof uuid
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
