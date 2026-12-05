-- What changed since: a note of every record of a person's that can be changed from more than one
-- device, so each app can ask what changed since it last looked (SPEC §8.10, FR-SYNC-03, D80).
--
-- One row per record, kept up to date by triggers on the records' own tables, so every write is
-- noted whatever made it (JPA, plain SQL, Undo). A row holds ids, a kind and a number, never a
-- health value.
--
-- The number (seq) is a per-person change counter, not a time, so devices with wrong clocks still
-- agree, and it's handed out as the change commits: a change that commits later always gets a
-- larger number, so an app that has seen number N has seen everything up to N. The triggers on the
-- records' tables only note the record (seq null); a deferred trigger numbers the notes at commit,
-- holding the person's counter for the moments it takes to commit. All of a transaction's notes
-- share one number.
--
-- A changed record's seq is its version (FR-SYNC-02).
--
-- Changes made by a cascade are noted too (a session's sets going with it), except everything going
-- with a deleted account, whose notes go with it.

-- Each person's counter, and the highest number the nightly sweep has removed: an app that last
-- looked before that has missed changes and reloads what it shows (FR-SYNC-04).
create table sync_counter (
    user_id       uuid primary key references app_user (id) on delete cascade,
    seq           bigint      not null default 0 check (seq >= 0),
    swept_through bigint      not null default 0 check (swept_through >= 0),
    created_at    timestamptz not null default now(),
    updated_at    timestamptz not null default now()
);

create table sync_change (
    user_id    uuid        not null references app_user (id) on delete cascade,
    kind       text        not null check (kind ~ '^[a-zA-Z]{1,40}$'),
    record_id  uuid        not null,
    -- The record it belongs to: a set's or an exercise's session, a milestone's goal.
    parent_id  uuid,
    -- Deleted, or soft-deleted (FR-SYNC-04).
    deleted    boolean     not null default false,
    -- Null while the change that wrote it is still committing.
    seq        bigint,
    changed_at timestamptz not null default now(),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    primary key (user_id, kind, record_id)
);

create index sync_change_since on sync_change (user_id, seq);
create index sync_change_age on sync_change (changed_at);

alter table sync_counter enable row level security;
create policy sync_counter_own_rows on sync_counter
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table sync_change enable row level security;
create policy sync_change_own_rows on sync_change
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

-- The app only reads them. The triggers write them with the owner's rights (security definer),
-- so a note never depends on which person a transaction has bound: the row's own user_id says
-- whose it is.
grant select on sync_counter to ${app_role};
grant select on sync_change to ${app_role};

-- Notes that a record changed. Not numbered yet: sync_number does that at commit.
create function sync_note(p_user uuid, p_kind text, p_record uuid, p_parent uuid, p_deleted boolean)
    returns void
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    -- The account is being deleted, and its rows are going with it.
    perform 1 from app_user where id = p_user;
    if not found then
        return;
    end if;
    insert into sync_change as c (user_id, kind, record_id, parent_id, deleted, seq, changed_at)
    values (p_user, p_kind, p_record, p_parent, p_deleted, null, now())
    on conflict (user_id, kind, record_id) do update
        set parent_id = excluded.parent_id,
            deleted = excluded.deleted,
            seq = null,
            changed_at = excluded.changed_at,
            updated_at = now();
end
$$;

-- Numbers a note as its transaction commits. The first note of a person's in a transaction takes
-- the next number from their counter, which stays locked until the commit, so a later commit always
-- gets a larger number; the transaction's other notes share it. A note that has gone by then, with
-- an account deleted in the same transaction (a demo rebuilt, say), is passed over.
create function sync_number() returns trigger
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
declare
    setting_name text := 'relentless_sync.seq_' || replace(new.user_id::text, '-', '');
    next_seq bigint := nullif(current_setting(setting_name, true), '')::bigint;
begin
    -- Numbered already by an earlier note of the same record, or gone with its account.
    if not exists (select 1 from sync_change
                   where user_id = new.user_id and kind = new.kind and record_id = new.record_id
                     and seq is null) then
        return null;
    end if;
    if next_seq is null then
        insert into sync_counter as k (user_id, seq) values (new.user_id, 1)
        on conflict (user_id) do update set seq = k.seq + 1, updated_at = now()
        returning seq into next_seq;
        perform set_config(setting_name, next_seq::text, true);
    end if;
    update sync_change set seq = next_seq
    where user_id = new.user_id and kind = new.kind and record_id = new.record_id and seq is null;
    return null;
end
$$;

create constraint trigger sync_change_number
    after insert or update on sync_change
    deferrable initially deferred
    for each row
    when (new.seq is null)
execute function sync_number();

-- The triggers on the records' tables. Each takes the kind as its argument.

-- A record with an id.
create function sync_note_record() returns trigger
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    if tg_op = 'DELETE' then
        perform sync_note(old.user_id, tg_argv[0], old.id, null, true);
    else
        perform sync_note(new.user_id, tg_argv[0], new.id, null, false);
    end if;
    return null;
end
$$;

-- An entry, soft-deleted with deleted_at.
create function sync_note_entry() returns trigger
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    if tg_op = 'DELETE' then
        perform sync_note(old.user_id, tg_argv[0], old.id, null, true);
    else
        perform sync_note(new.user_id, tg_argv[0], new.id, null, new.deleted_at is not null);
    end if;
    return null;
end
$$;

-- A part of a gym session: an exercise in it, or a set.
create function sync_note_in_session() returns trigger
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    if tg_op = 'DELETE' then
        perform sync_note(old.user_id, tg_argv[0], old.id, old.session_id, true);
    else
        perform sync_note(new.user_id, tg_argv[0], new.id, new.session_id, false);
    end if;
    return null;
end
$$;

-- A goal's milestone.
create function sync_note_in_goal() returns trigger
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    if tg_op = 'DELETE' then
        perform sync_note(old.user_id, tg_argv[0], old.id, old.target_id, true);
    else
        perform sync_note(new.user_id, tg_argv[0], new.id, new.target_id, false);
    end if;
    return null;
end
$$;

-- A goal's plan or pause, which is keyed by its goal.
create function sync_note_goal_part() returns trigger
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    if tg_op = 'DELETE' then
        perform sync_note(old.user_id, tg_argv[0], old.target_id, old.target_id, true);
    else
        perform sync_note(new.user_id, tg_argv[0], new.target_id, new.target_id, false);
    end if;
    return null;
end
$$;

revoke all on function sync_note(uuid, text, uuid, uuid, boolean) from public;

-- The records noted (FR-SYNC-02): gym sessions, their exercises and sets, blocks and their sessions,
-- entries, goals, the library, and settings. Device data reaches the server through entries and is
-- noted with them.
create trigger workout_session_sync after insert or update or delete on workout_session
    for each row execute function sync_note_record('session');
create trigger workout_exercise_sync after insert or update or delete on workout_exercise
    for each row execute function sync_note_in_session('sessionExercise');
create trigger set_entry_sync after insert or update or delete on set_entry
    for each row execute function sync_note_in_session('set');
create trigger block_sync after insert or update or delete on block
    for each row execute function sync_note_record('block');
create trigger session_template_sync after insert or update or delete on session_template
    for each row execute function sync_note_record('sessionTemplate');

create trigger food_entry_sync after insert or update or delete on food_entry
    for each row execute function sync_note_entry('food');
create trigger activity_entry_sync after insert or update or delete on activity_entry
    for each row execute function sync_note_entry('activity');
create trigger measurement_sync after insert or update or delete on measurement
    for each row execute function sync_note_entry('measurement');

create trigger derived_target_sync after insert or update or delete on derived_target
    for each row execute function sync_note_record('goal');
create trigger goal_milestone_sync after insert or update or delete on goal_milestone
    for each row execute function sync_note_in_goal('milestone');
create trigger goal_plan_sync after insert or update or delete on goal_plan
    for each row execute function sync_note_goal_part('goalPlan');
create trigger goal_pause_sync after insert or update or delete on goal_pause
    for each row execute function sync_note_goal_part('goalPause');

create trigger food_item_sync after insert or update or delete on food_item
    for each row execute function sync_note_record('foodItem');
create trigger meal_template_sync after insert or update or delete on meal_template
    for each row execute function sync_note_record('meal');
create trigger activity_item_sync after insert or update or delete on activity_item
    for each row execute function sync_note_record('activityItem');

create trigger setting_sync after insert or update or delete on setting
    for each row execute function sync_note_record('setting');
