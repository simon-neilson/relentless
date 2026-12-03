-- The person's exercises, programs, records and removed sessions are encrypted with their own data
-- key (SPEC FR-KEY-01), as workouts are (V202612031840): bytea, starting with 0 (not yet encrypted)
-- or 1 (encrypted). Exercises' names, aliases, starter keys, loads, steps, rests, notes and units;
-- blocks' names and lengths; session templates' names and their exercises' prescriptions; personal
-- records' figures; and the copies of a session removed from the Log, which RemovedWorkouts now
-- encrypts in code.
--
-- Stay readable: an exercise's equipment, weight rule and what its sets record, which are kinds
-- from fixed lists; and the muscle groups and muscles, the app's shared list of body parts that
-- exercises are credited to, which a person may add to but which hold no figure of theirs.
--
-- Names are no longer unique in the database, so ExerciseService checks them, as it already did
-- before saving. The entities check what the database checked.

do $$
declare
    found record;
begin
    for found in
        select c.conrelid::regclass as tab, c.conname
        from pg_constraint c
        where c.contype = 'c'
          and ((c.conrelid = 'exercise'::regclass
                and pg_get_constraintdef(c.oid) ~ '\m(name|base_load|weight_step|default_rest_s|notes|catalog_key|unit)\M')
            or (c.conrelid = 'template_exercise'::regclass
                and pg_get_constraintdef(c.oid)
                    ~ '\m(sets|rep_min|rep_max|rest_s|start_load|notes|duration_s|distance_m|count)\M')
            or (c.conrelid = 'block'::regclass and pg_get_constraintdef(c.oid) ~ '\m(name|weeks)\M')
            or (c.conrelid = 'session_template'::regclass and pg_get_constraintdef(c.oid) ~ '\mname\M'))
    loop
        execute format('alter table %s drop constraint %I', found.tab, found.conname);
    end loop;
end
$$;

drop index if exists exercise_name_in_use;
alter table exercise alter column aliases drop default, alter column notes drop default;
alter table exercise
    alter column name type bytea using '\x00'::bytea || convert_to(name, 'UTF8'),
    alter column aliases type bytea using '\x00'::bytea || convert_to(to_jsonb(aliases)::text, 'UTF8'),
    alter column base_load type bytea using '\x00'::bytea || convert_to(base_load::text, 'UTF8'),
    alter column weight_step type bytea using '\x00'::bytea || convert_to(weight_step::text, 'UTF8'),
    alter column default_rest_s type bytea using '\x00'::bytea || convert_to(default_rest_s::text, 'UTF8'),
    alter column notes type bytea using '\x00'::bytea || convert_to(notes, 'UTF8'),
    alter column catalog_key type bytea using '\x00'::bytea || convert_to(catalog_key, 'UTF8'),
    alter column unit type bytea using '\x00'::bytea || convert_to(unit, 'UTF8');
-- No aliases and no notes, waiting to be encrypted.
alter table exercise alter column aliases set default '\x005b5d'::bytea, alter column notes set default '\x00'::bytea;

alter table template_exercise alter column notes drop default;
alter table template_exercise
    alter column sets type bytea using '\x00'::bytea || convert_to(sets::text, 'UTF8'),
    alter column rep_min type bytea using '\x00'::bytea || convert_to(rep_min::text, 'UTF8'),
    alter column rep_max type bytea using '\x00'::bytea || convert_to(rep_max::text, 'UTF8'),
    alter column rest_s type bytea using '\x00'::bytea || convert_to(rest_s::text, 'UTF8'),
    alter column start_load type bytea using '\x00'::bytea || convert_to(start_load::text, 'UTF8'),
    alter column notes type bytea using '\x00'::bytea || convert_to(notes, 'UTF8'),
    alter column duration_s type bytea using '\x00'::bytea || convert_to(duration_s::text, 'UTF8'),
    alter column distance_m type bytea using '\x00'::bytea || convert_to(distance_m::text, 'UTF8'),
    alter column count type bytea using '\x00'::bytea || convert_to(count::text, 'UTF8');
alter table template_exercise alter column notes set default '\x00'::bytea;

alter table personal_record
    alter column value type bytea using '\x00'::bytea || convert_to(value::text, 'UTF8'),
    alter column at_load type bytea using '\x00'::bytea || convert_to(at_load::text, 'UTF8'),
    alter column previous_value type bytea using '\x00'::bytea || convert_to(previous_value::text, 'UTF8');

alter table block
    alter column name type bytea using '\x00'::bytea || convert_to(name, 'UTF8'),
    alter column weeks type bytea using '\x00'::bytea || convert_to(weeks::text, 'UTF8');

alter table session_template
    alter column name type bytea using '\x00'::bytea || convert_to(name, 'UTF8');

alter table workout_session_removed
    alter column session type bytea using '\x00'::bytea || convert_to(session::text, 'UTF8'),
    alter column exercises type bytea using '\x00'::bytea || convert_to(exercises::text, 'UTF8'),
    alter column sets type bytea using '\x00'::bytea || convert_to(sets::text, 'UTF8');
-- Kept as they were, except to encrypt them (SealingBackfill).
grant update (session, exercises, sets) on workout_session_removed to ${app_role};
