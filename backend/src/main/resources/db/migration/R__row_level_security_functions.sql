-- Who the current transaction acts for, and what a manager's share lets them see (SPEC §9.3, FR-SHR-07).
-- Row-level security policies call these, so they can't be dropped while a policy uses them: change a
-- body here, never its arguments or result.
--
-- A repeatable migration: Flyway runs it again whenever this file changes, after every versioned
-- migration. Each function here has its one current definition, so change it here, in place. See
-- "Database functions" in backend/README.md for the rules.

-- The user bound to the current transaction, or null. current_setting returns '' rather
-- than null once a pooled connection has had the setting, hence the nullif.
create or replace function current_app_user_id() returns uuid
    language sql
    stable
as
$$
select nullif(current_setting('app.user_id', true), '')::uuid
$$;

-- A manager's reads are limited by the database to what the share allows (FR-SHR-07, D74).
--
-- The sharing code binds a manager's read to the person and the share
-- (RowLevelSecurity.bindShare): app.user_id is the person, app.share_id the share. Then every
-- user-owned table gets a second, restrictive policy, share_scope, on top of its own: with no share
-- bound it changes nothing; with one bound, a table shows only the rows the share allows, most
-- show none, and nothing can be written but the share's own look (share, share_view).
--
-- Read-only while bound: a manager's read never writes the person's data, nor a cache worked out
-- from what's shared alone.
--
-- Deny by default: every table with row-level security gets share_scope, from V202612052030__share_scope.sql and
-- after every migration, and ShareScopeIntegrationTest fails a table without one.

-- The share bound to the current transaction, or null.
create or replace function current_share_id() returns uuid
    language sql
    stable
as
$$
select nullif(current_setting('app.share_id', true), '')::uuid
$$;

-- The bound share's categories, if it is live; null with no share bound.
create or replace function share_categories() returns uuid[]
    language plpgsql
    stable
as
$$
begin
    return (select s.categories from share s where s.id = current_share_id() and s.ended_at is null);
end
$$;

-- Whether the bound share is live and shares body measurements.
create or replace function share_body() returns boolean
    language plpgsql
    stable
as
$$
begin
    return coalesce((select s.body from share s where s.id = current_share_id() and s.ended_at is null), false);
end
$$;

-- Whether sessions with no type are shared: they are of the type sessions start as (FR-TRN-39),
-- which the sharing code knows from the person's catalogue and sets when it binds.
create or replace function share_untyped() returns boolean
    language sql
    stable
as
$$
select coalesce(nullif(current_setting('app.share_untyped', true), '')::boolean, false)
$$;

-- What a bound share sees, one function per kind of row. Each is plpgsql, so the planner never
-- inlines its subqueries into the policy: inlined, every query on a table planned the subqueries of
-- every table behind it, policies and all, and queries ran many times slower with no share bound.
-- They run only while a share is bound, and their own reads go through the tables' policies.

-- A category the share covers.
create or replace function share_sees_category(category uuid) returns boolean
    language plpgsql
    stable
as
$$
begin
    return category = any (share_categories());
end
$$;

-- A session type of a covered category; no type, when sessions with no type are shared.
create or replace function share_sees_type(type_id uuid) returns boolean
    language plpgsql
    stable
as
$$
begin
    if type_id is null then
        return share_untyped();
    end if;
    return exists (select 1 from session_type st where st.id = type_id);
end
$$;

-- A session the share shows.
create or replace function share_sees_session(session uuid) returns boolean
    language plpgsql
    stable
as
$$
begin
    return exists (select 1 from workout_session w where w.id = session);
end
$$;

-- A planned session the share shows.
create or replace function share_sees_template(template uuid) returns boolean
    language plpgsql
    stable
as
$$
begin
    return exists (select 1 from session_template t where t.id = template);
end
$$;

-- A block with a planned session the share shows.
create or replace function share_sees_block(block_id uuid) returns boolean
    language plpgsql
    stable
as
$$
begin
    return exists (select 1 from session_template t where t.block_id = share_sees_block.block_id);
end
$$;

-- An exercise done or planned in sessions the share shows.
create or replace function share_sees_exercise(exercise_id uuid) returns boolean
    language plpgsql
    stable
as
$$
begin
    return exists (select 1 from workout_exercise we where we.exercise_id = share_sees_exercise.exercise_id)
        or exists (select 1 from template_exercise te where te.exercise_id = share_sees_exercise.exercise_id);
end
$$;

-- A section a goal was set in.
create or replace function share_sees_section(section uuid) returns boolean
    language plpgsql
    stable
as
$$
begin
    return exists (select 1 from derived_target dt where dt.section_id = section);
end
$$;

-- A measurement type the share shows: body measurements are shared, and it isn't sensitive.
create or replace function share_sees_measurement_type(type_id uuid) returns boolean
    language plpgsql
    stable
as
$$
begin
    return share_body() and exists (select 1 from measurement_type mt where mt.id = type_id);
end
$$;

-- Gives every table with row-level security its share_scope, if it has none yet. Run by
-- V202612052030__share_scope.sql and after every migration (afterMigrate__share_scope.sql), so a table from a migration that runs
-- later, even one with an earlier version, never goes without.
create or replace function ensure_share_scope() returns void
    language plpgsql
as
$$
    declare
        t      text;
        rule   text;
        -- As their own policies allow: the share's rows, since the look is recorded while bound, and
        -- the person's keys, which reading a sealed value can need to unwrap or copy.
        own    text[] := array ['share', 'share_view', 'manager', 'user_data_key', 'data_key_copy'];
        rules  jsonb := jsonb_build_object(
            -- What reading anything needs: the person's account, settings and profile.
            'app_user', 'true',
            'setting', 'true',
            'calc_profile', 'true',
            -- Goals, so a shared one can be shown; the sharing code picks those whose metric is shared,
            -- and the figures behind any goal come only from the rows these policies show.
            'derived_target', 'true',
            'derived_target_version', 'true',
            'goal_plan', 'true',
            'goal_milestone', 'true',
            'goal_pause', 'true',
            -- The sections goals were set in, which a goal names; never another section.
            'context_section', 'share_sees_section(id)',
            -- Shared categories and their types.
            'session_category', 'share_sees_category(id)',
            'session_type', 'share_sees_category(category_id)',
            -- Sessions of those types, and what hangs off them.
            'workout_session', 'share_sees_type(session_type_id)',
            'workout_exercise', 'share_sees_session(session_id)',
            'set_entry', 'share_sees_session(session_id)',
            'personal_record', 'share_sees_session(session_id)',
            'session_total', 'share_sees_type(session_type_id)',
            -- The plan's sessions of those types, and the blocks they're in.
            'session_template', 'share_sees_type(session_type_id)',
            'template_exercise', 'share_sees_template(session_template_id)',
            'block', 'share_sees_block(id)',
            -- Exercises done or planned in those sessions.
            'exercise', 'share_sees_exercise(id)',
            -- Body measurements, when they're shared, and never of a sensitive type (FR-SHR-05).
            -- Units are sealed, so the sharing code narrows these to weight and tape measurements.
            'measurement_type', 'share_body() and not sensitive',
            'measurement', 'share_sees_measurement_type(type_id)'
        );
    begin
        for t in select c.relname
                 from pg_class c
                          join pg_namespace n on n.oid = c.relnamespace
                 where n.nspname = current_schema()
                   and c.relkind = 'r'
                   and c.relrowsecurity
                   and not exists (select 1 from pg_policy p where p.polrelid = c.oid and p.polname = 'share_scope')
            loop
                rule := coalesce(rules ->> t, 'false');
                if t = any (own) then
                    execute format(
                            'create policy share_scope on %I as restrictive for all using (true) with check (true)', t);
                else
                    execute format(
                            'create policy share_scope on %I as restrictive for all '
                                || 'using ((select current_share_id()) is null or (%s)) '
                                || 'with check ((select current_share_id()) is null)',
                            t, rule);
                end if;
            end loop;
    end
$$;
