-- Measurements' values are encrypted with the person's own data key (SPEC FR-KEY-01), as food and
-- activity entries' are (V202612031720, V202612031740): bytea, starting with 0 (not yet encrypted)
-- or 1 (encrypted). Which type a reading is (type_id) and its definition version stay readable.
-- A sensitive reading's value_text is already encrypted by the app (SPEC §9.2) and is sealed again.

alter table measurement
    drop constraint if exists measurement_value_text_check,
    drop constraint if exists measurement_note_check,
    drop constraint if exists measurement_source_app_check,
    drop constraint if exists measurement_source_device_check;

alter table measurement
    alter column value_num type bytea using '\x00'::bytea || convert_to(value_num::text, 'UTF8'),
    alter column value_num2 type bytea using '\x00'::bytea || convert_to(value_num2::text, 'UTF8'),
    alter column value_text type bytea using '\x00'::bytea || convert_to(value_text, 'UTF8'),
    alter column note type bytea using '\x00'::bytea || convert_to(note, 'UTF8'),
    alter column source_app type bytea using '\x00'::bytea || convert_to(source_app, 'UTF8'),
    alter column source_device type bytea using '\x00'::bytea || convert_to(source_device, 'UTF8');
