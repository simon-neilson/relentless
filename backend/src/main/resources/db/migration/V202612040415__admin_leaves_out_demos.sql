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


-- The demo accounts' AI use in [p_from, p_to), as one figure: calls and cost, no one's label.
create function admin_demo_ai(p_from timestamptz, p_to timestamptz)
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
