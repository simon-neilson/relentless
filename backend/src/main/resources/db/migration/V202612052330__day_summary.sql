-- Each day's figures from its entries, kept so the engine doesn't read a person's whole history of
-- entries on every screen (FR-ENG-03 still holds: a change marks its day to be summed again).
--
-- One row per person per day the engine has read. The figures (a day's food totals, active burn,
-- steps, movement and sessions) are one value sealed with the person's data key (FR-KEY-01), like
-- the entries they come from; only the date stays readable. stats.source.DaySummaries reads them,
-- works out the days that have none or are marked, and writes those back once its transaction has
-- committed.
--
-- Kept current by triggers on the tables a day's figures come from, so every write marks its day
-- whatever made it (JPA, plain SQL, Undo, imports): the day's record goes back to null and its stamp
-- moves on. A day worked out while it was being changed is written back only if its stamp hasn't
-- moved since it was read, so a figure is never older than the entries.
--
-- What a row holds:
--   record null    the day changed, and is summed again on the next read
--   record empty   nothing on the day: no food, activity or override
--   record sealed  the day's figures, with what they were worked out under (the person's session
--                  types and active-burn source): a change to those makes them stale too
-- version is the code's way of summing (DaySummaries.VERSION): rows of another version are summed
-- again.
create table day_summary (
    user_id    uuid        not null references app_user (id) on delete cascade,
    date       date        not null,
    version    smallint    not null,
    stamp      bigint      not null,
    record     bytea,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    primary key (user_id, date)
);

create sequence day_summary_stamp;

alter table day_summary enable row level security;
create policy day_summary_own_rows on day_summary
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

-- The app reads rows and writes back the days it summed; only the triggers mark or remove them.
grant select, insert, update on day_summary to ${app_role};

-- Marks a person's day to be summed again. A day not read yet gets a marked row too, so a read
-- that summed it meanwhile can't write it back.
create function day_summary_touch(p_user uuid, p_date date) returns void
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
create function day_summary_touch_activity(p_user uuid, p_entry uuid) returns void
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
create function day_summary_entry_changed() returns trigger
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

create trigger food_entry_day_summary after insert or update or delete on food_entry
    for each row execute function day_summary_entry_changed();
create trigger activity_entry_day_summary after insert or update or delete on activity_entry
    for each row execute function day_summary_entry_changed();

-- A logged gym session's watch kcal counts on its entry's day.
create function day_summary_session_changed() returns trigger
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

create trigger workout_session_day_summary after insert or delete on workout_session
    for each row execute function day_summary_session_changed();
create trigger workout_session_day_summary_update after update on workout_session
    for each row
    when (old.watch_kcal is distinct from new.watch_kcal
        or old.activity_entry_id is distinct from new.activity_entry_id)
execute function day_summary_session_changed();

-- A device workout's own burn is kept on its record of where it came from.
create function day_summary_ref_changed() returns trigger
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

create trigger external_ref_day_summary after insert or update or delete on external_ref
    for each row execute function day_summary_ref_changed();

-- An override changes its day, and an entry it leaves out changes that entry's day.
create function day_summary_touch_override(p_user uuid, p_date date, p_target uuid) returns void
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

create function day_summary_override_changed() returns trigger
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

create trigger override_day_summary after insert or update or delete on override
    for each row execute function day_summary_override_changed();
