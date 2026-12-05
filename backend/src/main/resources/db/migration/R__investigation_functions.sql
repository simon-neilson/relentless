-- Investigations that start themselves (SPEC FR-ADM-19): the poke the investigation task claims and reports on.
--
-- A repeatable migration: Flyway runs it again whenever this file changes, after every versioned
-- migration. Each function here has its one current definition, so change it here, in place. See
-- "Database functions" in backend/README.md for the rules.

-- Who the investigator reads the Problems page as: the longest-standing admin. The admin_*
-- functions check the role again for every read.
create or replace function investigator_admin() returns uuid
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select user_id from admin_grant order by granted_at, user_id limit 1
$$;
revoke all on function investigator_admin() from public;
grant execute on function investigator_admin() to ${app_role};

-- Marks a note or a problem as waiting, then claims a poke if the last one is old enough: a note
-- waits p_note_gap at most, a problem p_problem_gap. Returns one row (the window's start and what
-- started it) when the caller should poke, and none when it shouldn't yet.
create or replace function investigation_poke_claim(p_note boolean, p_problem boolean, p_note_gap interval,
                                         p_problem_gap interval)
    returns table (since timestamptz, reason text)
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
declare
    r investigation_poke;
begin
    select * into r from investigation_poke where id = 1 for update;
    r.note_pending := r.note_pending or p_note;
    r.problem_pending := r.problem_pending or p_problem;
    if (r.note_pending or r.problem_pending)
        and (r.last_at is null
            or r.last_at <= now() - case when r.note_pending then p_note_gap else p_problem_gap end) then
        since := coalesce(r.window_from, r.last_at, now() - interval '7 days');
        reason := case when r.note_pending then 'note' else 'problem' end;
        update investigation_poke
        set last_at = now(), window_from = null, note_pending = false, problem_pending = false
        where id = 1;
        return next;
    else
        update investigation_poke
        set note_pending = r.note_pending, problem_pending = r.problem_pending
        where id = 1;
    end if;
end
$$;
revoke all on function investigation_poke_claim(boolean, boolean, interval, interval) from public;
grant execute on function investigation_poke_claim(boolean, boolean, interval, interval) to ${app_role};

-- A claimed poke that didn't get through: what it was for waits again, and the next poke's window
-- starts where this one's did.
create or replace function investigation_poke_failed(p_since timestamptz, p_reason text) returns void
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    update investigation_poke
    set window_from     = least(coalesce(window_from, p_since), p_since),
        note_pending    = note_pending or p_reason = 'note',
        problem_pending = problem_pending or p_reason <> 'note'
    where id = 1;
end
$$;
revoke all on function investigation_poke_failed(timestamptz, text) from public;
grant execute on function investigation_poke_failed(timestamptz, text) to ${app_role};

-- What the last send got back: 0 when it never got an answer.
create or replace function investigation_poke_outcome(p_status integer, p_error text) returns void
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
create or replace function investigation_poke_state()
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
