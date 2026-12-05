-- The coach's outputs and every chat are encrypted with the person's own data key (SPEC FR-KEY-01),
-- as entries are (V202612031720): bytea, starting with 0 (not yet encrypted) or 1 (encrypted). An
-- output's cited figures, alerts, proposals and uncited figures (its question, text and transcript
-- were already encrypted), what a paused chat waits for, and each message: its content, its text
-- and what was done in it. Why an output failed is one of the app's own codes, so it stays readable.

alter table coach_output
    alter column stats_refs drop default,
    alter column alerts drop default,
    alter column proposals drop default,
    alter column uncited_figures drop default;

alter table coach_output
    alter column stats_refs type bytea using '\x00'::bytea || convert_to(stats_refs::text, 'UTF8'),
    alter column alerts type bytea using '\x00'::bytea || convert_to(alerts::text, 'UTF8'),
    alter column proposals type bytea using '\x00'::bytea || convert_to(proposals::text, 'UTF8'),
    alter column uncited_figures type bytea using '\x00'::bytea || convert_to(uncited_figures::text, 'UTF8');

-- None, waiting to be encrypted.
alter table coach_output
    alter column stats_refs set default '\x005b5d'::bytea,
    alter column alerts set default '\x005b5d'::bytea,
    alter column proposals set default '\x005b5d'::bytea,
    alter column uncited_figures set default '\x005b5d'::bytea;

alter table conversation
    alter column pending type bytea using '\x00'::bytea || convert_to(pending::text, 'UTF8');

alter table conversation_message
    alter column content type bytea using '\x00'::bytea || convert_to(content::text, 'UTF8'),
    alter column display_text type bytea using '\x00'::bytea || convert_to(display_text, 'UTF8'),
    alter column events type bytea using '\x00'::bytea || convert_to(events::text, 'UTF8');

-- Messages are never changed, except to encrypt a waiting value (FR-KEY-14).
grant update (content, display_text, events) on conversation_message to ${app_role};
