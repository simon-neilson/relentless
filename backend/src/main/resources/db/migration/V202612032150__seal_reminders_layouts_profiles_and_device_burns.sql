-- More of what describes a person is encrypted with their own data key (SPEC FR-KEY-01), as
-- entries are (V202612031720): bytea, starting with 0 (not yet encrypted) or 1 (encrypted).
-- Reminders' names, Today's saved layout, the engine's saved settings and their labels, body
-- photos' notes, a source's mapping from its labels to the person's sessions, and the burn a
-- device kept on a workout's record.
--
-- Stay readable: when a reminder is due and when it's quiet (days and minutes of the day, which
-- schedule a push without the key), what a reminder opens (a kind), a photo's pose (a kind), and
-- which device sent a record, which says where it came from like the app beside it, and groups
-- sync status by source. The entities and services check what the database checked.

alter table custom_reminder drop constraint if exists custom_reminder_name_check;
alter table custom_reminder
    alter column name type bytea using '\x00'::bytea || convert_to(name, 'UTF8');

alter table today_layout
    alter column cards type bytea using '\x00'::bytea || convert_to(cards::text, 'UTF8'),
    alter column metrics type bytea using '\x00'::bytea || convert_to(metrics::text, 'UTF8');

alter table calc_profile drop constraint if exists calc_profile_label_check;
alter table calc_profile alter column label drop default;
alter table calc_profile
    alter column params type bytea using '\x00'::bytea || convert_to(params::text, 'UTF8'),
    alter column label type bytea using '\x00'::bytea || convert_to(label, 'UTF8');
alter table calc_profile alter column label set default '\x00'::bytea;

alter table body_photo drop constraint if exists body_photo_note_check;
alter table body_photo
    alter column note type bytea using '\x00'::bytea || convert_to(note, 'UTF8');

alter table source_connection alter column mapping drop default;
alter table source_connection
    alter column mapping type bytea using '\x00'::bytea || convert_to(mapping::text, 'UTF8');
alter table source_connection alter column mapping set default '\x005b5d'::bytea;

alter table external_ref
    drop constraint if exists external_ref_active_kcal_check,
    drop constraint if exists external_ref_total_kcal_check;
alter table external_ref
    alter column active_kcal type bytea using '\x00'::bytea || convert_to(active_kcal::text, 'UTF8'),
    alter column total_kcal type bytea using '\x00'::bytea || convert_to(total_kcal::text, 'UTF8');
