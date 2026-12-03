-- Coverage checklists are encrypted with the person's own data key (SPEC FR-KEY-01), as entries
-- are (V202612031720): bytea, starting with 0 (not yet encrypted) or 1 (encrypted). The items a
-- person added (their label, hint and review interval) and the notes on where each item stands.
-- A note on a sensitive section is also encrypted inside, as before (note_encrypted).
--
-- Stay readable: item keys, which are the app's own for default items and random for a person's
-- own (CoverageService), and an interview's focus item, which is one of those keys; an item's
-- importance and status, which are kinds. The entities check what the database checked.

alter table coverage_template
    drop constraint if exists coverage_template_label_check,
    drop constraint if exists coverage_template_prompt_hint_check,
    drop constraint if exists coverage_template_review_interval_days_check;
alter table coverage_template alter column prompt_hint drop default;
alter table coverage_template
    alter column label type bytea using '\x00'::bytea || convert_to(label, 'UTF8'),
    alter column prompt_hint type bytea using '\x00'::bytea || convert_to(prompt_hint, 'UTF8'),
    alter column review_interval_days type bytea
        using '\x00'::bytea || convert_to(review_interval_days::text, 'UTF8');
alter table coverage_template alter column prompt_hint set default '\x00'::bytea;

alter table coverage_state alter column note drop default;
alter table coverage_state
    alter column note type bytea using '\x00'::bytea || convert_to(note, 'UTF8');
alter table coverage_state alter column note set default '\x00'::bytea;
