-- More of what people logged and said is encrypted with their own data key (SPEC FR-KEY-01), as
-- entries are (V202612031720): bytea, starting with 0 (not yet encrypted) or 1 (encrypted).
-- Changesets' descriptions ("Logged lunch: …"), overrides' figures and reasons, drafts' titles,
-- proposals, entries and notes, interviews' state, and the coach's suggestions on a figure's
-- working with the ones put off. The entities and WorkingSuggestionsService check what the
-- database checked. A draft item's source reference and the entries it replaces are ids, and a
-- suggestion's figure is the app's own key, so they stay readable.

alter table changeset drop constraint if exists changeset_description_check;
alter table changeset
    alter column description type bytea using '\x00'::bytea || convert_to(description, 'UTF8');

alter table override
    drop constraint if exists override_reason_check;
alter table override
    alter column value type bytea using '\x00'::bytea || convert_to(value::text, 'UTF8'),
    alter column reason type bytea using '\x00'::bytea || convert_to(reason, 'UTF8');

alter table draft drop constraint if exists draft_title_check;
alter table draft alter column proposals drop default;
alter table draft
    alter column title type bytea using '\x00'::bytea || convert_to(title, 'UTF8'),
    alter column proposals type bytea using '\x00'::bytea || convert_to(proposals::text, 'UTF8');
-- None, waiting to be encrypted.
alter table draft alter column proposals set default '\x005b5d'::bytea;

alter table draft_item drop constraint if exists draft_item_note_check;
alter table draft_item
    alter column entry type bytea using '\x00'::bytea || convert_to(entry::text, 'UTF8'),
    alter column note type bytea using '\x00'::bytea || convert_to(note, 'UTF8');

alter table interview
    alter column state type bytea using '\x00'::bytea || convert_to(state, 'UTF8');

alter table working_suggestion alter column dismissed drop default;
alter table working_suggestion
    alter column body type bytea using '\x00'::bytea || convert_to(body::text, 'UTF8'),
    alter column dismissed type bytea using '\x00'::bytea || convert_to(dismissed::text, 'UTF8');
-- None put off, waiting to be encrypted.
alter table working_suggestion alter column dismissed set default '\x005b5d'::bytea;
