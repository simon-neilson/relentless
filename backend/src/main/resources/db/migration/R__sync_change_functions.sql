-- What changed since (SPEC §8.10, FR-SYNC-03, FR-SYNC-04): the functions that note each changed
-- record, and the one that numbers the notes at commit.
--
-- A repeatable migration: Flyway runs it again whenever this file changes, after every versioned
-- migration. Each function here has its one current definition, so change it here, in place. See
-- "Database functions" in backend/README.md for the rules. V202612052300__sync_changes.sql
-- creates them too, as its triggers need them straight away.

create or replace function sync_note(p_user uuid, p_kind text, p_record uuid, p_parent uuid, p_deleted boolean)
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

create or replace function sync_number() returns trigger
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

create or replace function sync_note_record() returns trigger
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

create or replace function sync_note_entry() returns trigger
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

create or replace function sync_note_in_session() returns trigger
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

create or replace function sync_note_in_goal() returns trigger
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

create or replace function sync_note_goal_part() returns trigger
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
