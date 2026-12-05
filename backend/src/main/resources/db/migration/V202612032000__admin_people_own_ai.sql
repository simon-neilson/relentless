-- Your own AI in the admin console (SPEC FR-OWN-09): admin_people also says which provider a person
-- has connected, by its id only. Never the key, the address or a model's name.

drop function admin_people();

create function admin_people()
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
        from app_user u;
end
$$;

revoke all on function admin_people() from public;
grant execute on function admin_people() to ${app_role};
