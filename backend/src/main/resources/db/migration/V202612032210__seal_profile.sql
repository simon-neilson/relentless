-- A person's date of birth, sex and height are health data (SPEC FR-KEY-01) and are encrypted with
-- their own data key, as entries are (V202612031720): bytea, starting with 0 (not yet encrypted) or
-- 1 (encrypted). Email, sign-in subjects and the preferred name stay as they are, because signing
-- in finds the account before any key is unlocked. AppUser checks what the database checked.

alter table app_user
    drop constraint if exists app_user_sex_check,
    drop constraint if exists app_user_height_cm_check;
alter table app_user
    alter column dob type bytea using '\x00'::bytea || convert_to(dob::text, 'UTF8'),
    alter column sex type bytea using '\x00'::bytea || convert_to(sex, 'UTF8'),
    alter column height_cm type bytea using '\x00'::bytea || convert_to(height_cm::text, 'UTF8');
