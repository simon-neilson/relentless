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
-- Deny by default: every table with row-level security gets share_scope, here and after every
-- migration, and ShareScopeIntegrationTest fails a table without one.

-- The share bound to the current transaction, or null.
create function current_share_id() returns uuid
    language sql
    stable
as
$$
select nullif(current_setting('app.share_id', true), '')::uuid
$$;

-- The bound share's categories, if it is live; null with no share bound.
create function share_categories() returns uuid[]
    language sql
    stable
as
$$
select s.categories from share s where s.id = current_share_id() and s.ended_at is null
$$;

-- Whether the bound share is live and shares body measurements.
create function share_body() returns boolean
    language sql
    stable
as
$$
select coalesce((select s.body from share s where s.id = current_share_id() and s.ended_at is null), false)
$$;

-- Whether sessions with no type are shared: they are of the type sessions start as (FR-TRN-39),
-- which the sharing code knows from the person's catalogue and sets when it binds.
create function share_untyped() returns boolean
    language sql
    stable
as
$$
select coalesce(nullif(current_setting('app.share_untyped', true), '')::boolean, false)
$$;

-- Gives every table with row-level security its share_scope, if it has none yet. Run here and
-- after every migration (afterMigrate__share_scope.sql), so a table from a migration that runs
-- later, even one with an earlier version, never goes without.
create function ensure_share_scope() returns void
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
            'context_section', 'exists (select 1 from derived_target dt where dt.section_id = context_section.id)',
            -- Shared categories and their types.
            'session_category', 'id = any (share_categories())',
            'session_type', 'category_id = any (share_categories())',
            -- Sessions of those types, and what hangs off them.
            'workout_session', '(session_type_id is null and share_untyped()) or exists (select 1 from session_type st where st.id = workout_session.session_type_id)',
            'workout_exercise', 'exists (select 1 from workout_session w where w.id = workout_exercise.session_id)',
            'set_entry', 'exists (select 1 from workout_session w where w.id = set_entry.session_id)',
            'personal_record', 'exists (select 1 from workout_session w where w.id = personal_record.session_id)',
            'session_total', 'exists (select 1 from session_type st where st.id = session_total.session_type_id)',
            -- The plan's sessions of those types, and the blocks they're in.
            'session_template', '(session_type_id is null and share_untyped()) or exists (select 1 from session_type st where st.id = session_template.session_type_id)',
            'template_exercise', 'exists (select 1 from session_template t where t.id = template_exercise.session_template_id)',
            'block', 'exists (select 1 from session_template t where t.block_id = block.id)',
            -- Exercises done or planned in those sessions.
            'exercise', 'exists (select 1 from workout_exercise we where we.exercise_id = exercise.id) or exists (select 1 from template_exercise te where te.exercise_id = exercise.id)',
            -- Body measurements, when they're shared, and never of a sensitive type (FR-SHR-05).
            -- Units are sealed, so the sharing code narrows these to weight and tape measurements.
            'measurement_type', 'share_body() and not sensitive',
            'measurement', 'share_body() and exists (select 1 from measurement_type mt where mt.id = measurement.type_id)'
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
                                || 'using (current_share_id() is null or (%s)) '
                                || 'with check (current_share_id() is null)',
                            t, rule);
                end if;
            end loop;
    end
$$;

select ensure_share_scope();
