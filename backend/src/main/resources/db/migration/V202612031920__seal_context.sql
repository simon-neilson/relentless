-- What people tell their coach is encrypted with their own data key (SPEC FR-KEY-01), as entries
-- are (V202612031720): bytea, starting with 0 (not yet encrypted) or 1 (encrypted). Sections'
-- titles and text, every version of them, and the coach's proposed changes and reasons. Sensitive
-- sections' text was already encrypted with the same key (FieldCipher); it is sealed as it stands.
-- A section's type and the tasks it goes to are keys the app finds sections by, not anything the
-- person wrote, so they stay readable.

alter table context_section drop constraint if exists context_section_title_check;
alter table context_section alter column body_md drop default;

alter table context_section
    alter column title type bytea using '\x00'::bytea || convert_to(title, 'UTF8'),
    alter column body_md type bytea using '\x00'::bytea || convert_to(body_md, 'UTF8');

-- Empty, waiting to be encrypted.
alter table context_section alter column body_md set default '\x00'::bytea;

alter table context_section_version
    alter column title type bytea using '\x00'::bytea || convert_to(title, 'UTF8'),
    alter column body_md type bytea using '\x00'::bytea || convert_to(body_md, 'UTF8');

-- Versions are never changed, except to encrypt a waiting value (FR-KEY-14).
grant update (title, body_md) on context_section_version to ${app_role};

alter table context_proposal
    alter column body_md type bytea using '\x00'::bytea || convert_to(body_md, 'UTF8'),
    alter column reason type bytea using '\x00'::bytea || convert_to(reason, 'UTF8');
