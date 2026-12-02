-- The function each AI call served (SPEC FR-ADM-09). A new call records it when it's made: the
-- function of the request it was made in, else the one its agent serves (usage/functions.yml).
-- Earlier calls take the function their agent serves today.

alter table usage_ledger add column function text check (function ~ '^[a-z][a-z0-9_]{0,39}$');

update usage_ledger set function = case task
    when 'assistant' then 'log'
    when 'photo' then 'log'
    when 'nutritionist' then 'log'
    when 'post_log_feedback' then 'log'
    when 'backfill' then 'imports'
    when 'import_map' then 'imports'
    when 'interview' then 'your_coach'
    when 'context_extract' then 'your_coach'
    when 'briefing' then 'coach'
    when 'weekly_review' then 'coach'
    when 'ask' then 'coach'
    when 'session_review' then 'training'
    when 'session_burn' then 'training'
    when 'block_interview' then 'training'
    when 'block_draft' then 'training'
    when 'body_photo_check' then 'body_photos'
    when 'body_photo_analysis' then 'body_photos'
    when 'working_suggest' then 'trends'
    when 'working_ask' then 'trends'
end;

create index usage_ledger_at_idx on usage_ledger (at);

drop function admin_ai_calls(timestamptz, timestamptz);

-- Every AI call in [p_from, p_to), one row each, with nothing that says who or what: the person's
-- label, their own calendar day, the function, the agent (task), the model, tokens, cost, latency and outcome.
-- No ids, no conversation, no text.
create function admin_ai_calls(p_from timestamptz, p_to timestamptz)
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
        where e.at >= p_from
          and e.at < p_to;
end
$$;

revoke all on function admin_ai_calls(timestamptz, timestamptz) from public;
grant execute on function admin_ai_calls(timestamptz, timestamptz) to ${app_role};
