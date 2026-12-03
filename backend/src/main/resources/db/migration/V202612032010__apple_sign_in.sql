-- Sign in with Apple, beside Google (SPEC FR-IOS-02, D33).
--
-- apple_subject is the Apple account's stable id (the ID token's "sub" claim). An account is
-- found by it, never by email. apple_refresh_token is the refresh token Apple gives for the
-- account's first Apple sign-in, sealed by the server's key (Cloud KMS in production) and bound to
-- the account. It's kept only to revoke the account's Apple tokens when the account is deleted,
-- as Apple requires.

alter table app_user
    add column apple_subject text,
    add column apple_refresh_token bytea,
    add constraint app_user_apple_subject_key unique (apple_subject),
    drop constraint app_user_has_a_sign_in,
    add constraint app_user_has_a_sign_in
        check (password_hash is not null or google_subject is not null or apple_subject is not null);

-- Like auth_user_id_by_google_subject: sign-in looks the account up before row-level security
-- knows who the user is, so this returns only an id.
create function auth_user_id_by_apple_subject(p_subject text) returns uuid
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select id from app_user where apple_subject = p_subject
$$;

revoke all on function auth_user_id_by_apple_subject(text) from public;
grant execute on function auth_user_id_by_apple_subject(text) to ${app_role};
