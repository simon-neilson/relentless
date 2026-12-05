-- Sign-in lookups: the narrow ways the app role finds an account before it knows who it is (SPEC §9.3).
--
-- A repeatable migration: Flyway runs it again whenever this file changes, after every versioned
-- migration. Each function here has its one current definition, so change it here, in place. See
-- "Database functions" in backend/README.md for the rules.

-- Sign-in needs to find a user before it knows who they are. These narrow lookups run
-- with the owner's rights (security definer) and return only an id or a yes/no, never a
-- row. They are the only way the app role can reach across users.
create or replace function auth_user_id_by_email(p_email text) returns uuid
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select id from app_user where email = p_email
$$;
revoke all on function auth_user_id_by_email(text) from public;
grant execute on function auth_user_id_by_email(text) to ${app_role};

create or replace function auth_user_id_by_refresh_token(p_token_hash bytea) returns uuid
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select user_id from refresh_token where token_hash = p_token_hash
$$;
revoke all on function auth_user_id_by_refresh_token(bytea) from public;
grant execute on function auth_user_id_by_refresh_token(bytea) to ${app_role};

-- A session (refresh-token family) is active while it has an unrevoked token. Sign-out
-- and reuse detection revoke the whole family, which ends its access tokens too.
create or replace function auth_session_active(p_family_id uuid) returns boolean
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select exists (select 1 from refresh_token where family_id = p_family_id and revoked_at is null)
$$;
revoke all on function auth_session_active(uuid) from public;
grant execute on function auth_session_active(uuid) to ${app_role};

-- The account a sign-in session belongs to while it's active, else null. A demo profile's live
-- account is replaced when its data moves forward, and its sessions move with it, so an access
-- token names the right account only if the session still belongs to it.
create or replace function auth_session_user(p_family_id uuid) returns uuid
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select user_id from refresh_token where family_id = p_family_id and revoked_at is null limit 1
$$;
revoke all on function auth_session_user(uuid) from public;
grant execute on function auth_session_user(uuid) to ${app_role};

-- Whether an account is a demo one; null when there's no such account. Like the other auth_
-- lookups, it runs before row-level security knows who is asking.
create or replace function auth_user_is_demo(p_user_id uuid) returns boolean
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select demo from app_user where id = p_user_id
$$;
revoke all on function auth_user_is_demo(uuid) from public;
grant execute on function auth_user_is_demo(uuid) to ${app_role};

-- Like auth_user_id_by_email: sign-in looks the account up before row-level security knows
-- who the user is, so this returns only an id.
create or replace function auth_user_id_by_google_subject(p_subject text) returns uuid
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

-- Like auth_user_id_by_google_subject: sign-in looks the account up before row-level security
-- knows who the user is, so this returns only an id.
create or replace function auth_user_id_by_apple_subject(p_subject text) returns uuid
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

-- Like auth_user_id_by_google_subject: sign-in looks the account up before row-level security
-- knows who the user is, so this returns only an id.
create or replace function auth_user_id_by_microsoft_subject(p_subject text) returns uuid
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
