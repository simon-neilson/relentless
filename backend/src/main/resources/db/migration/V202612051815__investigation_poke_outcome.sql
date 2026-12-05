-- Investigations start themselves (SPEC FR-ADM-19, D70): what happened to the last poke, so a poke
-- that the task refuses or never reaches shows somewhere other than the server's logs. Only times,
-- an HTTP status and the error's kind: nothing from any report.
alter table investigation_poke
    add column last_ok_at  timestamptz,
    add column last_status integer,
    add column last_error  text;

-- What the last send got back: 0 when it never got an answer.
create function investigation_poke_outcome(p_status integer, p_error text) returns void
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    update investigation_poke
    set last_status = p_status,
        last_error  = nullif(left(p_error, 300), ''),
        last_ok_at  = case when p_status between 200 and 299 then now() else last_ok_at end
    where id = 1;
end
$$;

revoke all on function investigation_poke_outcome(integer, text) from public;
grant execute on function investigation_poke_outcome(integer, text) to ${app_role};

-- The poke's state for the investigator: when it last tried, when one last got through, and what's
-- waiting.
create function investigation_poke_state()
    returns table (last_at timestamptz, last_ok_at timestamptz, last_status integer, last_error text,
                   window_from timestamptz, note_pending boolean, problem_pending boolean)
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select last_at, last_ok_at, last_status, last_error, window_from, note_pending, problem_pending
from investigation_poke
where id = 1
$$;

revoke all on function investigation_poke_state() from public;
grant execute on function investigation_poke_state() to ${app_role};
