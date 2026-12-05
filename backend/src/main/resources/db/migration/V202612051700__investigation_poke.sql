-- Investigations start themselves (SPEC FR-ADM-19, D70): when a Something's off note is sent or a new
-- problem is recorded, the server pokes the owner's investigation task, at most once every few
-- minutes. This one row says when it last did and what's waiting. No health data, no person: only
-- times and two flags.
create table investigation_poke (
    id              smallint primary key check (id = 1),
    -- When the last poke was sent, or tried.
    last_at         timestamptz,
    -- The start of a window a failed poke didn't deliver, so the next one covers it.
    window_from     timestamptz,
    note_pending    boolean not null default false,
    problem_pending boolean not null default false
);
insert into investigation_poke (id) values (1);

-- The app role reaches the row only through the two functions below.
alter table investigation_poke enable row level security;
revoke all on investigation_poke from ${app_role};

-- Marks a note or a problem as waiting, then claims a poke if the last one is old enough: a note
-- waits p_note_gap at most, a problem p_problem_gap. Returns one row (the window's start and what
-- started it) when the caller should poke, and none when it shouldn't yet.
create function investigation_poke_claim(p_note boolean, p_problem boolean, p_note_gap interval,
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
create function investigation_poke_failed(p_since timestamptz, p_reason text) returns void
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

-- Who the investigator reads the Problems page as: the longest-standing admin. The admin_*
-- functions check the role again for every read.
create function investigator_admin() returns uuid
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
