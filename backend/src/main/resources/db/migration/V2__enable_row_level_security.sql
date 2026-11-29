-- Row-level security (SPEC §9.3): the second layer of per-user isolation.
--
-- The service layer scopes every query by user_id. As a second layer, it also sets
-- app.user_id at the start of each transaction (RowLevelSecurity.bindUser), and these
-- policies only let the app role see and change that user's rows. If nothing is bound,
-- the app role sees no user-owned rows at all.
--
-- Table owners (the migrator) bypass these policies; the app role never does. invite is
-- system-owned and has no policies (see V1).

-- The user bound to the current transaction, or null. current_setting returns '' rather
-- than null once a pooled connection has had the setting, hence the nullif.
create function current_app_user_id() returns uuid
    language sql
    stable
as
$$
select nullif(current_setting('app.user_id', true), '')::uuid
$$;

alter table app_user enable row level security;
create policy app_user_own_row on app_user
    using (id = current_app_user_id())
    with check (id = current_app_user_id());

alter table refresh_token enable row level security;
create policy refresh_token_own_rows on refresh_token
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table consent enable row level security;
create policy consent_own_rows on consent
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table setting enable row level security;
create policy setting_own_rows on setting
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

-- Users read their own audit events. Any transaction may append an event for its own
-- user, or a system event with no user.
alter table audit_event enable row level security;
create policy audit_event_read_own on audit_event for select
    using (user_id = current_app_user_id());
create policy audit_event_append on audit_event for insert
    with check (user_id is null or user_id = current_app_user_id());

-- Sign-in needs to find a user before it knows who they are. These narrow lookups run
-- with the owner's rights (security definer) and return only an id or a yes/no, never a
-- row. They are the only way the app role can reach across users.

create function auth_user_id_by_email(p_email text) returns uuid
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select id from app_user where email = p_email
$$;

create function auth_user_id_by_refresh_token(p_token_hash bytea) returns uuid
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select user_id from refresh_token where token_hash = p_token_hash
$$;

-- A session (refresh-token family) is active while it has an unrevoked token. Sign-out
-- and reuse detection revoke the whole family, which ends its access tokens too.
create function auth_session_active(p_family_id uuid) returns boolean
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select exists (select 1 from refresh_token where family_id = p_family_id and revoked_at is null)
$$;

revoke all on function auth_user_id_by_email(text) from public;
revoke all on function auth_user_id_by_refresh_token(bytea) from public;
revoke all on function auth_session_active(uuid) from public;
grant execute on function auth_user_id_by_email(text) to ${app_role};
grant execute on function auth_user_id_by_refresh_token(bytea) to ${app_role};
grant execute on function auth_session_active(uuid) to ${app_role};
