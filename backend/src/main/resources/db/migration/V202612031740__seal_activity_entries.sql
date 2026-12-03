-- Activity entries' values are encrypted with the person's own data key (SPEC FR-KEY-01), as food
-- entries' are (V202612031720): bytea, starting with 0 (not yet encrypted) or 1 (encrypted). The
-- activity's type is a name the person sees, so it's sealed too; the entity checks what the
-- database checked.

alter table activity_entry
    drop constraint if exists activity_entry_type_check,
    drop constraint if exists activity_entry_description_check,
    drop constraint if exists activity_entry_duration_min_check,
    drop constraint if exists activity_entry_steps_check,
    drop constraint if exists activity_entry_distance_km_check,
    drop constraint if exists activity_entry_active_kcal_check,
    drop constraint if exists activity_entry_source_app_check,
    drop constraint if exists activity_entry_source_device_check,
    drop constraint if exists activity_entry_confidence_check;

alter table activity_entry alter column assumptions drop default;

alter table activity_entry
    alter column type type bytea using '\x00'::bytea || convert_to(type, 'UTF8'),
    alter column description type bytea using '\x00'::bytea || convert_to(description, 'UTF8'),
    alter column duration_min type bytea using '\x00'::bytea || convert_to(duration_min::text, 'UTF8'),
    alter column steps type bytea using '\x00'::bytea || convert_to(steps::text, 'UTF8'),
    alter column distance_km type bytea using '\x00'::bytea || convert_to(distance_km::text, 'UTF8'),
    alter column active_kcal type bytea using '\x00'::bytea || convert_to(active_kcal::text, 'UTF8'),
    alter column source_app type bytea using '\x00'::bytea || convert_to(source_app, 'UTF8'),
    alter column source_device type bytea using '\x00'::bytea || convert_to(source_device, 'UTF8'),
    alter column confidence type bytea using '\x00'::bytea || convert_to(confidence::text, 'UTF8'),
    alter column assumptions type bytea using '\x00'::bytea || convert_to(to_jsonb(assumptions)::text, 'UTF8');
