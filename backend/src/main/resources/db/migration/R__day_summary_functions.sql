-- The day summaries' functions (V202612052330__day_summary.sql): they mark a person's day to be
-- summed again whenever a table its figures come from changes. Each runs with the owner's rights, so
-- a mark never depends on which person a transaction has bound: the row's own user_id says whose
-- day it is.

-- Marks a person's day to be summed again. A day not read yet gets a marked row too, so a read
-- that summed it meanwhile can't write it back.
create or replace function day_summary_touch(p_user uuid, p_date date) returns void
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    if p_user is null or p_date is null then
        return;
    end if;
    -- The account is being deleted, and its rows are going with it.
    perform 1 from app_user where id = p_user;
    if not found then
        return;
    end if;
    insert into day_summary as s (user_id, date, version, stamp, record)
    values (p_user, p_date, 0, nextval('day_summary_stamp'), null)
    on conflict (user_id, date) do update
        set record = null,
            stamp = excluded.stamp,
            updated_at = now();
end
$$;

revoke all on function day_summary_touch(uuid, date) from public;

-- An activity entry's day, for the rows that hang off one.
create or replace function day_summary_touch_activity(p_user uuid, p_entry uuid) returns void
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    if p_entry is not null then
        perform day_summary_touch(p_user, (select occurred_on from activity_entry where id = p_entry));
    end if;
end
$$;

revoke all on function day_summary_touch_activity(uuid, uuid) from public;

-- Food and activity entries: the day they were on, and the day they're on now.
create or replace function day_summary_entry_changed() returns trigger
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    if tg_op in ('UPDATE', 'DELETE') then
        perform day_summary_touch(old.user_id, old.occurred_on);
    end if;
    if tg_op in ('INSERT', 'UPDATE')
        and (tg_op = 'INSERT' or new.occurred_on is distinct from old.occurred_on
             or new.user_id is distinct from old.user_id) then
        perform day_summary_touch(new.user_id, new.occurred_on);
    end if;
    return null;
end
$$;

-- A logged gym session's watch kcal counts on its entry's day.
create or replace function day_summary_session_changed() returns trigger
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    if tg_op in ('UPDATE', 'DELETE') then
        perform day_summary_touch_activity(old.user_id, old.activity_entry_id);
    end if;
    if tg_op in ('INSERT', 'UPDATE') then
        perform day_summary_touch_activity(new.user_id, new.activity_entry_id);
    end if;
    return null;
end
$$;

-- A device workout's own burn is kept on its record of where it came from.
create or replace function day_summary_ref_changed() returns trigger
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    if tg_op in ('UPDATE', 'DELETE') and old.entity_type = 'activity_entry' then
        perform day_summary_touch_activity(old.user_id, old.entity_id);
    end if;
    if tg_op in ('INSERT', 'UPDATE') and new.entity_type = 'activity_entry' then
        perform day_summary_touch_activity(new.user_id, new.entity_id);
    end if;
    return null;
end
$$;

-- An override changes its day, and an entry it leaves out changes that entry's day.
create or replace function day_summary_touch_override(p_user uuid, p_date date, p_target uuid) returns void
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    perform day_summary_touch(p_user, p_date);
    if p_target is not null then
        perform day_summary_touch(p_user, (select occurred_on from food_entry where id = p_target));
        perform day_summary_touch_activity(p_user, p_target);
    end if;
end
$$;

revoke all on function day_summary_touch_override(uuid, date, uuid) from public;

create or replace function day_summary_override_changed() returns trigger
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    if tg_op in ('UPDATE', 'DELETE') then
        perform day_summary_touch_override(old.user_id, old.date, old.target_entry_id);
    end if;
    if tg_op in ('INSERT', 'UPDATE') then
        perform day_summary_touch_override(new.user_id, new.date, new.target_entry_id);
    end if;
    return null;
end
$$;
