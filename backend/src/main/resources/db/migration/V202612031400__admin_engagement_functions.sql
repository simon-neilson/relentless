-- The admin console's engagement figures (SPEC FR-ADM-05 to FR-ADM-08). Like admin_ai_calls, each
-- function runs as the owner, checks the caller holds the admin role, and returns labels, days,
-- counts and costs only: never an id, a goal, an entry or anything a person wrote (FR-ADM-02).

-- Each account, by label: when they joined (their own day), their AI budget setting if they set one,
-- and what their AI has cost this month in their timezone.
create function admin_people()
    returns table (
        member_no        bigint,
        is_caller        boolean,
        joined_on        date,
        budget_aud       numeric,
        ai_month_aud     numeric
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
                        0)
        from app_user u;
end
$$;

revoke all on function admin_people() from public;
grant execute on function admin_people() to ${app_role};

-- Use per person, day, function and client in [p_from, p_to] (FR-ADM-05), and whether the person
-- had a goal that day, so a day that saw goals can count as a goal check. Days before a person's
-- use was first counted are filled from what they saved and their AI calls, marked
-- 'saved_changes': function null, active, one request per change or call. Background syncs don't
-- count as something the person saved.
create function admin_usage_days(p_from date, p_to date)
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
                 join app_user u on u.id = r.user_id;
end
$$;

revoke all on function admin_usage_days(date, date) from public;
grant execute on function admin_usage_days(date, date) to ${app_role};
