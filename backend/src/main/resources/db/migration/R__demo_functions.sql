-- Demo accounts (SPEC FR-ACC-12, FR-ADM-14): copying, moving and deleting them.
--
-- A repeatable migration: Flyway runs it again whenever this file changes, after every versioned
-- migration. Each function here has its one current definition, so change it here, in place. See
-- "Database functions" in backend/README.md for the rules.

-- Replaces each id in a value with its copy's, for ids kept inside text and JSON.
create or replace function demo_remap(p_value text) returns text
    language plpgsql
    stable
    set search_path = app, pg_temp
as
$$
declare
    found text[];
    result text := p_value;
    copy uuid;
begin
    if p_value is null or p_value !~ '[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}' then
        return p_value;
    end if;
    for found in select regexp_matches(p_value, '[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}', 'g')
        loop
            select new_id into copy from pg_temp.demo_id_map where old_id = found[1]::uuid;
            if copy is not null then
                result := replace(result, found[1], copy::text);
            end if;
        end loop;
    return result;
end
$$;
revoke all on function demo_remap(text) from public;

-- Copies one demo account into a new demo account, row by row, and returns the new account's id.
-- Only the tables named in copied are copied. Each row gets a new id, and every id that pointed at
-- a copied row, whether a foreign key, a plain uuid column or an id inside text or JSON, points at
-- its copy. Every date and time moves forward by p_shift_days.
--
-- A new table that holds an account's rows goes in copied or not_copied below: until it does, the
-- copy refuses to run, and DemoAccountsIntegrationTest fails.
--
-- Not copied: sign-in sessions and AI usage (they move with demo_move_sessions instead), the audit
-- trail, admin rights, keys, connections to outside services, photos and uploaded files, and
-- problems, notes and first uses, which belong to whoever used the demo then. Nor day summaries:
-- the copy's entries mark their days as they're written, and its first read sums them. Nor the
-- change notes (FR-SYNC-03): the copy's own rows are noted as they're written, under the new account.
create or replace function demo_copy_account(p_from uuid, p_shift_days integer) returns uuid
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
declare
    -- The account's tables that a copy takes, by name. A table that holds an account's rows (it has
    -- user_id) must be named here or in not_copied: a copy refuses to run while one is in neither.
    copied     constant text[] := array [
        'activity_entry', 'activity_item', 'ai_task_setting', 'bank_feed_account',
        'bank_feed_connection', 'block', 'block_interview', 'calc_profile', 'calendar_feed',
        'changeset', 'coach_output', 'cold_pack', 'coming_up_item', 'consent', 'context_proposal',
        'context_section', 'context_section_version', 'conversation', 'conversation_message',
        'coverage_state', 'coverage_template', 'custom_reminder', 'day', 'derived_target',
        'derived_target_version', 'device_day_hub', 'draft', 'draft_item', 'entity_revision',
        'estimate_cache', 'estimate_reuse', 'exercise', 'exercise_duplicate_dismissal',
        'exercise_merge', 'exercise_merge_item', 'exercise_muscle', 'external_ref',
        'feedback_actioner', 'food_entry', 'food_estimate', 'food_item', 'goal_milestone',
        'goal_pause', 'goal_plan', 'habit_tick', 'health_sync_state', 'hr_daily', 'hr_sample',
        'hr_sample_day', 'interview', 'key_approval', 'key_inbox', 'manager', 'meal_template',
        'measurement', 'measurement_type', 'measurement_type_version', 'metric_choice',
        'money_account', 'money_balance', 'money_budget', 'money_budget_limit', 'money_category',
        'money_file_mapping', 'money_import', 'money_rule', 'money_settings', 'money_transaction',
        'muscle', 'muscle_group', 'override', 'own_ai_attempt', 'personal_record', 'quiet_period',
        'referral', 'session_category', 'session_proposal', 'session_template', 'session_total',
        'session_type', 'set_entry', 'setting', 'sleep_session', 'steps_by_hour',
        'template_exercise', 'today_layout', 'working_suggestion', 'workout_exercise',
        'workout_session', 'workout_session_removed'];
    -- Not copied: see above.
    not_copied constant text[] := array [
        'refresh_token', 'usage_ledger', 'usage_day', 'audit_event', 'admin_grant', 'data_key_copy',
        'own_ai_connection', 'source_connection', 'body_photo', 'body_photo_analysis',
        'body_photo_pending', 'context_upload', 'import_job', 'problem_report', 'feedback_note', 'first_use',
        'day_summary', 'sync_change', 'sync_counter'];
    unsorted   text;
    new_user  uuid := gen_random_uuid();
    tables    text[];
    done      text[] := array []::text[];
    progress  boolean;
    t         text;
    cols      text;
    exprs     text;
    sets      text;
    joins     text;
    col       record;
    n         integer;
begin
    if not coalesce((select demo from app_user where id = p_from), false) then
        raise exception 'Only a demo account can be copied';
    end if;

    create temporary table if not exists demo_id_map
    (
        old_id uuid primary key,
        new_id uuid not null
    ) on commit drop;
    truncate demo_id_map;
    insert into demo_id_map values (p_from, new_user);

    -- The account itself: the profile, a made-up address, and no way to sign in but the demo.
    select string_agg(quote_ident(a.attname), ', ' order by a.attnum),
           string_agg(case a.attname
                          when 'id' then quote_literal(new_user) || '::uuid'
                          when 'email' then quote_literal('demo-' || new_user || '@demo.invalid')
                          when 'demo' then 'true'
                          when 'password_hash' then 'null'
                          when 'google_subject' then 'null'
                          when 'apple_subject' then 'null'
                          when 'apple_refresh_token' then 'null'
                          when 'dob' then 'dob'
                          else case format_type(a.atttypid, null)
                                   when 'timestamp with time zone' then quote_ident(a.attname) ||
                                                                        ' + make_interval(days => ' || p_shift_days || ')'
                                   else quote_ident(a.attname) end
                          end, ', ' order by a.attnum)
    into cols, exprs
    from pg_attribute a
    where a.attrelid = 'app.app_user'::regclass
      and a.attnum > 0
      and not a.attisdropped
      and a.attname <> 'member_no';
    execute format('insert into app.app_user (%s) select %s from app.app_user where id = $1', cols, exprs) using p_from;

    -- The tables to copy: those named in copied. Every table that holds an account's rows must be
    -- named in copied or not_copied, and every name in copied must be such a table.
    select string_agg(c.relname::text, ', ' order by c.relname)
    into unsorted
    from pg_class c
             join pg_namespace s on s.oid = c.relnamespace
    where s.nspname = 'app'
      and c.relkind = 'r'
      and c.relname <> 'app_user'
      and c.relname <> all (copied)
      and c.relname <> all (not_copied)
      and exists (select 1
                  from pg_attribute a
                  where a.attrelid = c.oid
                    and a.attname = 'user_id'
                    and not a.attisdropped);
    if unsorted is not null then
        raise exception 'Demo copy: name these tables in copied or not_copied in demo_copy_account (R__demo_functions.sql): %',
            unsorted;
    end if;

    select array_agg(c.relname::text order by c.relname)
    into tables
    from pg_class c
             join pg_namespace s on s.oid = c.relnamespace
    where s.nspname = 'app'
      and c.relkind = 'r'
      and c.relname = any (copied)
      and exists (select 1
                  from pg_attribute a
                  where a.attrelid = c.oid
                    and a.attname = 'user_id'
                    and not a.attisdropped);
    if coalesce(array_length(tables, 1), 0) <> array_length(copied, 1) then
        raise exception 'Demo copy: these names in copied are not tables with user_id: %',
            array_to_string(array(select unnest(copied) except select unnest(tables)), ', ');
    end if;

    -- A new id for every row that has one.
    foreach t in array tables
        loop
            if exists (select 1
                       from pg_attribute a
                       where a.attrelid = ('app.' || t)::regclass
                         and a.attname = 'id'
                         and a.atttypid = 'uuid'::regtype
                         and not a.attisdropped) then
                execute format('insert into demo_id_map select id, gen_random_uuid() from app.%I where user_id = $1', t)
                    using p_from;
            end if;
        end loop;

    -- Copy each table once every table it needs (by a foreign key that can't be empty) is copied. A
    -- foreign key that can be empty is left empty at first and filled in at the end, so rows that
    -- point at each other, or at their own table, still copy.
    loop
        progress := false;
        foreach t in array tables
            loop
                continue when t = any (done);
                continue when exists (select 1
                                      from pg_constraint f
                                               join pg_attribute a on a.attrelid = f.conrelid and a.attnum = f.conkey[1]
                                      where f.contype = 'f'
                                        and f.conrelid = ('app.' || t)::regclass
                                        and f.confrelid <> ('app.' || t)::regclass
                                        and f.confrelid <> 'app.app_user'::regclass
                                        and a.attnotnull
                                        and (select relname::text from pg_class where oid = f.confrelid) = any (tables)
                                        and not (select relname::text from pg_class where oid = f.confrelid) = any (done));

                select string_agg(quote_ident(a.attname), ', ' order by a.attnum),
                       string_agg(case
                                      when a.attname = 'user_id' then quote_literal(new_user) || '::uuid'
                                      when not a.attnotnull and exists (select 1
                                                                        from pg_constraint f
                                                                        where f.contype = 'f'
                                                                          and f.conrelid = a.attrelid
                                                                          and f.conkey = array [a.attnum]
                                                                          and f.confrelid <> 'app.app_user'::regclass)
                                          then 'null'
                                      when a.atttypid = 'uuid'::regtype
                                          then format('coalesce((select new_id from demo_id_map where old_id = %1$I), %1$I)',
                                                      a.attname)
                                      when a.atttypid = 'date'::regtype then format('%I + %s', a.attname, p_shift_days)
                                      when a.atttypid in ('timestamptz'::regtype, 'timestamp'::regtype)
                                          then format('%I + make_interval(days => %s)', a.attname, p_shift_days)
                                      when a.atttypid = 'jsonb'::regtype then format('app.demo_remap(%I::text)::jsonb', a.attname)
                                      when a.atttypid = 'text'::regtype then format('app.demo_remap(%I)', a.attname)
                                      else quote_ident(a.attname)
                                      end, ', ' order by a.attnum)
                into cols, exprs
                from pg_attribute a
                where a.attrelid = ('app.' || t)::regclass
                  and a.attnum > 0
                  and not a.attisdropped
                  and a.attgenerated = '';
                execute format('insert into app.%I (%s) select %s from app.%I where user_id = $1', t, cols, exprs, t)
                    using p_from;
                done := done || t;
                progress := true;
            end loop;
        exit when array_length(done, 1) = array_length(tables, 1);
        if not progress then
            raise exception 'Demo copy: the tables left need each other: %', array_to_string(tables, ', ');
        end if;
    end loop;

    -- Fill in the foreign keys left empty, now every row they point at is there.
    foreach t in array tables
        loop
            sets := null;
            joins := '';
            n := 0;
            for col in select a.attname, (select relname::text from pg_class where oid = f.confrelid) as target
                       from pg_attribute a
                                join pg_constraint f on f.conrelid = a.attrelid and f.conkey = array [a.attnum]
                       where f.contype = 'f'
                         and a.attrelid = ('app.' || t)::regclass
                         and not a.attnotnull
                         and f.confrelid <> 'app.app_user'::regclass
                loop
                    n := n + 1;
                    if col.target = any (tables) then
                        sets := concat_ws(', ', sets, format('%I = m%s.new_id', col.attname, n));
                        joins := joins || format(' left join demo_id_map m%s on m%s.old_id = s.%I', n, n, col.attname);
                    end if;
                end loop;
            if sets is not null then
                execute format(
                        'update app.%1$I d set %2$s from app.%1$I s join demo_id_map k on k.old_id = s.id %3$s'
                            || ' where s.user_id = $1 and d.id = k.new_id',
                        t, sets, joins) using p_from;
            end if;
        end loop;

    return new_user;
end
$$;
revoke all on function demo_copy_account(uuid, integer) from public;
grant execute on function demo_copy_account(uuid, integer) to ${app_role};

-- Moves a demo account's sign-in sessions and AI use to another demo account, so the people signed
-- in to a demo stay signed in when its data moves forward or is reset.
create or replace function demo_move_sessions(p_from uuid, p_to uuid) returns void
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    if (select count(*) from app_user where id in (p_from, p_to) and demo) <> 2 then
        raise exception 'Sessions move only between demo accounts';
    end if;
    update refresh_token set user_id = p_to where user_id = p_from;
    update usage_ledger set user_id = p_to where user_id = p_from;
    update usage_day set user_id = p_to where user_id = p_from;
end
$$;
revoke all on function demo_move_sessions(uuid, uuid) from public;
grant execute on function demo_move_sessions(uuid, uuid) to ${app_role};

-- Deletes a demo account and everything in it. Only ever a demo account.
create or replace function demo_delete_account(p_user_id uuid) returns boolean
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    delete from app_user where id = p_user_id and demo;
    return found;
end
$$;
revoke all on function demo_delete_account(uuid) from public;
grant execute on function demo_delete_account(uuid) to ${app_role};

-- What every demo account together has spent on AI since a time, in A$, for the demo AI cap.
create or replace function demo_ai_spend_since(p_from timestamptz) returns numeric
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select coalesce(sum(e.est_cost_aud), 0)
from usage_ledger e
         join app_user u on u.id = e.user_id
where u.demo
  and e.at >= p_from
$$;
revoke all on function demo_ai_spend_since(timestamptz) from public;
grant execute on function demo_ai_spend_since(timestamptz) to ${app_role};

-- A demo manager (SPEC FR-SHR-13): a made-up trainer among the demo profiles, whose People are
-- other demo profiles sharing with them, so the feature can be shown without anyone's real data.
--
-- Nothing the API does can give the manager role (FR-SHR-01), and a share is normally made only by
-- the person, from a code. These two functions do both, for demo accounts only: each refuses any
-- account that isn't one.

-- Makes a demo account a manager, with the name and title people see and the Manager terms agreed.
create or replace function demo_link_manager(p_manager uuid, p_name text, p_title text, p_terms_version integer)
    returns void
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    if not coalesce((select demo from app_user where id = p_manager), false) then
        raise exception 'Only a demo account' using errcode = '42501';
    end if;
    insert into manager (user_id, display_name, title)
    values (p_manager, p_name, coalesce(p_title, ''))
    on conflict (user_id) do update set display_name = excluded.display_name, title = excluded.title;
    if not exists (select 1
                   from consent
                   where user_id = p_manager
                     and kind = 'MANAGER_TERMS'
                     and withdrawn_at is null
                     and version >= p_terms_version) then
        insert into consent (id, user_id, kind, version, granted_at)
        values (gen_random_uuid(), p_manager, 'MANAGER_TERMS', p_terms_version, now());
    end if;
end
$$;
revoke all on function demo_link_manager(uuid, text, text, integer) from public;
grant execute on function demo_link_manager(uuid, text, text, integer) to ${app_role};

-- Has one demo account share with a demo manager: the person's session categories with these keys
-- (one they don't have is left out), and body measurements if asked. A share already live between
-- them is kept as it is. Returns the share's id.
create or replace function demo_share(p_person uuid, p_manager uuid, p_categories text[], p_body boolean,
                           p_consent_version integer)
    returns uuid
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
declare
    found uuid;
begin
    if p_person = p_manager
        or not coalesce((select demo from app_user where id = p_person), false)
        or not coalesce((select demo from app_user where id = p_manager), false)
        or not exists (select 1 from manager where user_id = p_manager) then
        raise exception 'Only between demo accounts, with a demo manager' using errcode = '42501';
    end if;
    select id into found from share where person_id = p_person and manager_id = p_manager and ended_at is null;
    if found is not null then
        return found;
    end if;
    found := gen_random_uuid();
    insert into share (id, person_id, manager_id, categories, body, started_at)
    values (found,
            p_person,
            p_manager,
            coalesce((select array_agg(id order by key)
                      from session_category
                      where user_id = p_person
                        and key = any (p_categories)), '{}'),
            p_body,
            now());
    insert into consent (id, user_id, kind, version, granted_at, share_id)
    values (gen_random_uuid(), p_person, 'SHARE', p_consent_version, now(), found);
    return found;
end
$$;
revoke all on function demo_share(uuid, uuid, text[], boolean, integer) from public;
grant execute on function demo_share(uuid, uuid, text[], boolean, integer) to ${app_role};
