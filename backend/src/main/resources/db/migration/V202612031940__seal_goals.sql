-- Goals are encrypted with the person's own data key (SPEC FR-KEY-01), as entries are
-- (V202612031720): bytea, starting with 0 (not yet encrypted) or 1 (encrypted). A goal's name,
-- reason, what it measures, its figures and unit, each version of them, and its plan's figures.
-- How it compares, how often, its status and its dates stay readable: they're the app's own kinds.
-- Names and reasons of sensitive goals were already encrypted with the same key; they are sealed as
-- they stand. The entities and MilestoneStore check what the database checked.

alter table derived_target
    drop constraint if exists derived_target_metric_check,
    drop constraint if exists derived_target_unit_check;

-- The unnamed check that a range's upper figure is at least its lower one.
do $$
declare
    found record;
begin
    for found in
        select conname from pg_constraint
        where conrelid = 'derived_target'::regclass and contype = 'c'
          and pg_get_constraintdef(oid) like '%value_high%'
    loop
        execute format('alter table derived_target drop constraint %I', found.conname);
    end loop;
end
$$;

alter table derived_target
    alter column rationale drop default,
    alter column unit drop default;

alter table derived_target
    alter column name type bytea using '\x00'::bytea || convert_to(name, 'UTF8'),
    alter column rationale type bytea using '\x00'::bytea || convert_to(rationale, 'UTF8'),
    alter column metric type bytea using '\x00'::bytea || convert_to(metric, 'UTF8'),
    alter column value type bytea using '\x00'::bytea || convert_to(value::text, 'UTF8'),
    alter column value_high type bytea using '\x00'::bytea || convert_to(value_high::text, 'UTF8'),
    alter column unit type bytea using '\x00'::bytea || convert_to(unit, 'UTF8');

-- Empty, waiting to be encrypted.
alter table derived_target
    alter column rationale set default '\x00'::bytea,
    alter column unit set default '\x00'::bytea;

alter table derived_target_version
    alter column name type bytea using '\x00'::bytea || convert_to(name, 'UTF8'),
    alter column rationale type bytea using '\x00'::bytea || convert_to(rationale, 'UTF8'),
    alter column metric type bytea using '\x00'::bytea || convert_to(metric, 'UTF8'),
    alter column value type bytea using '\x00'::bytea || convert_to(value::text, 'UTF8'),
    alter column value_high type bytea using '\x00'::bytea || convert_to(value_high::text, 'UTF8'),
    alter column unit type bytea using '\x00'::bytea || convert_to(unit, 'UTF8'),
    alter column milestones type bytea using '\x00'::bytea || convert_to(milestones::text, 'UTF8');

-- Versions are never changed, except to encrypt a waiting value (FR-KEY-14).
grant update (name, rationale, metric, value, value_high, unit, milestones) on derived_target_version to ${app_role};

alter table goal_plan
    alter column start_value type bytea using '\x00'::bytea || convert_to(start_value::text, 'UTF8');

alter table goal_milestone
    alter column value type bytea using '\x00'::bytea || convert_to(value::text, 'UTF8');
