-- Sign in with Google replaces email and password (SPEC §9.3, FR-ACC-01).
--
-- google_subject is the Google account's stable id (the ID token's "sub" claim). An account made
-- before Google sign-in keeps its password until it is linked to a Google account, either while
-- signed in or by signing in with Google using the same verified email. Linking clears the
-- password, so from then on Google is the only way in. Accounts made with Google never have one.

alter table app_user
    add column google_subject text,
    alter column password_hash drop not null,
    add constraint app_user_google_subject_key unique (google_subject),
    add constraint app_user_has_a_sign_in check (password_hash is not null or google_subject is not null);

-- Like auth_user_id_by_email (V2): sign-in looks the account up before row-level security knows
-- who the user is, so this returns only an id.
create function auth_user_id_by_google_subject(p_subject text) returns uuid
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select id from app_user where google_subject = p_subject
$$;

revoke all on function auth_user_id_by_google_subject(text) from public;
grant execute on function auth_user_id_by_google_subject(text) to ${app_role};
