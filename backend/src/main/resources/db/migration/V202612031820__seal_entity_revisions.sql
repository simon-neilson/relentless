-- The history's before and after states are encrypted with the person's own data key (SPEC
-- FR-KEY-01), as the entries they copy are: bytea, starting with 0 (not yet encrypted) or 1
-- (encrypted). Which entity, which change and the dates stay readable.
--
-- Revisions are never changed by the app, but the sealing backfill must replace a waiting value
-- with its encrypted form. So the app role may update these two columns and nothing else; row-level
-- security still keeps it to the person's own rows.

alter table entity_revision
    alter column before type bytea using '\x00'::bytea || convert_to(before::text, 'UTF8'),
    alter column after type bytea using '\x00'::bytea || convert_to(after::text, 'UTF8');

grant update (before, after) on entity_revision to ${app_role};
