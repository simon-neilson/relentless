-- Sign in with Microsoft, beside Google and Apple (SPEC FR-ACC-01, D59).
--
-- microsoft_subject is the Microsoft account's stable id: its tenant and object ids ("tid/oid"),
-- which Microsoft recommends over the email for finding an account. An account is found by it,
-- never by email. A demo account (D58) has no sign-in of its own, Microsoft's included.

alter table app_user
    add column microsoft_subject text,
    add constraint app_user_microsoft_subject_key unique (microsoft_subject),
    drop constraint app_user_has_a_sign_in,
    add constraint app_user_has_a_sign_in
        check (password_hash is not null or google_subject is not null or apple_subject is not null
            or microsoft_subject is not null or demo),
    drop constraint app_user_demo_has_no_sign_in,
    add constraint app_user_demo_has_no_sign_in
        check (not demo or (password_hash is null and google_subject is null and apple_subject is null
            and microsoft_subject is null));

-- Like auth_user_id_by_google_subject: sign-in looks the account up before row-level security
-- knows who the user is, so this returns only an id.
create function auth_user_id_by_microsoft_subject(p_subject text) returns uuid
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select id from app_user where microsoft_subject = p_subject
$$;

revoke all on function auth_user_id_by_microsoft_subject(text) from public;
grant execute on function auth_user_id_by_microsoft_subject(text) to ${app_role};
