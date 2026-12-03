-- Imports are encrypted with the person's own data key (SPEC FR-KEY-01), as entries are
-- (V202612031720): bytea, starting with 0 (not yet encrypted) or 1 (encrypted). The file's name,
-- its sheets and rows, the mapping, what itemising has staged, the notes and the error. What a run
-- would cost in tokens and dollars and how many days it has done are usage, not health data, and
-- stay readable, as Usage's counts do. ImportJob checks what the database checked.

alter table import_job
    drop constraint if exists import_job_file_name_check,
    drop constraint if exists import_job_error_check;
alter table import_job alter column staged drop default, alter column notes drop default;
alter table import_job
    alter column file_name type bytea using '\x00'::bytea || convert_to(file_name, 'UTF8'),
    alter column sheets type bytea using '\x00'::bytea || convert_to(sheets::text, 'UTF8'),
    alter column sheet type bytea using '\x00'::bytea || convert_to(sheet, 'UTF8'),
    alter column rows type bytea using '\x00'::bytea || convert_to(rows::text, 'UTF8'),
    alter column mapping type bytea using '\x00'::bytea || convert_to(mapping::text, 'UTF8'),
    alter column staged type bytea using '\x00'::bytea || convert_to(staged::text, 'UTF8'),
    alter column notes type bytea using '\x00'::bytea || convert_to(notes::text, 'UTF8'),
    alter column error type bytea using '\x00'::bytea || convert_to(error, 'UTF8');
-- Nothing staged and no notes, waiting to be encrypted.
alter table import_job alter column staged set default '\x007b7d'::bytea, alter column notes set default '\x007b7d'::bytea;
