-- Measurement types' names and definitions are encrypted with the person's own data key (SPEC
-- FR-KEY-01), as entries are (V202612031720): bytea, starting with 0 (not yet encrypted) or 1
-- (encrypted). The label, unit, aliases and the definition (what, how, when, with what), and each
-- earlier version of the definition.
--
-- Stay readable: the key, which is the type's id and finds its readings; what kind of value it
-- holds; whether its values are sensitive; and whether a new definition compares with the last.
-- A type the person makes now gets a random key (MeasurementTypeService), so its id doesn't show
-- its name. MeasurementType checks what the database checked.

alter table measurement_type
    drop constraint if exists measurement_type_label_check,
    drop constraint if exists measurement_type_unit_check,
    drop constraint if exists measurement_type_def_what_check,
    drop constraint if exists measurement_type_def_how_check,
    drop constraint if exists measurement_type_def_timing_check,
    drop constraint if exists measurement_type_def_equipment_check;
alter table measurement_type
    alter column aliases drop default,
    alter column def_what drop default,
    alter column def_how drop default,
    alter column def_timing drop default,
    alter column def_equipment drop default;
alter table measurement_type
    alter column label type bytea using '\x00'::bytea || convert_to(label, 'UTF8'),
    alter column unit type bytea using '\x00'::bytea || convert_to(unit, 'UTF8'),
    alter column aliases type bytea using '\x00'::bytea || convert_to(to_jsonb(aliases)::text, 'UTF8'),
    alter column def_what type bytea using '\x00'::bytea || convert_to(def_what, 'UTF8'),
    alter column def_how type bytea using '\x00'::bytea || convert_to(def_how, 'UTF8'),
    alter column def_timing type bytea using '\x00'::bytea || convert_to(def_timing, 'UTF8'),
    alter column def_equipment type bytea using '\x00'::bytea || convert_to(def_equipment, 'UTF8');
-- None, waiting to be encrypted.
alter table measurement_type
    alter column aliases set default '\x005b5d'::bytea,
    alter column def_what set default '\x00'::bytea,
    alter column def_how set default '\x00'::bytea,
    alter column def_timing set default '\x00'::bytea,
    alter column def_equipment set default '\x00'::bytea;

alter table measurement_type_version
    alter column def_what type bytea using '\x00'::bytea || convert_to(def_what, 'UTF8'),
    alter column def_how type bytea using '\x00'::bytea || convert_to(def_how, 'UTF8'),
    alter column def_timing type bytea using '\x00'::bytea || convert_to(def_timing, 'UTF8'),
    alter column def_equipment type bytea using '\x00'::bytea || convert_to(def_equipment, 'UTF8');
-- Kept as they were, except to encrypt them (SealingBackfill).
grant update (def_what, def_how, def_timing, def_equipment) on measurement_type_version to ${app_role};
