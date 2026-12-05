-- Sharing with a manager (SPEC §4.26): manager codes, referrals and who a manager can see.
--
-- A repeatable migration: Flyway runs it again whenever this file changes, after every versioned
-- migration. Each function here has its one current definition, so change it here, in place. See
-- "Database functions" in backend/README.md for the rules.

-- The operator's commands (backend README, "Managers"). Run as the owner; the app role can't.
create or replace function grant_manager(p_email text, p_name text, p_title text, p_allowance integer default 20)
    returns text
    language plpgsql
    security invoker
    set search_path = app, pg_temp
as
$$
declare
    v_user   uuid;
    v_member bigint;
begin
    select id, member_no into v_user, v_member from app_user where lower(email) = lower(p_email);
    if v_user is null then
        raise exception 'No account has that email';
    end if;
    insert into manager (user_id, display_name, title, signup_allowance)
    values (v_user, p_name, coalesce(p_title, ''), p_allowance)
    on conflict (user_id) do update
        set display_name = excluded.display_name, title = excluded.title,
            signup_allowance = excluded.signup_allowance, updated_at = now();
    insert into audit_event (id, user_id, actor, action, resource_type, resource_id, at)
    values (gen_random_uuid(), v_user, 'ADMIN', 'MANAGER_GRANTED', 'manager', v_user::text, now());
    return 'Member ' || v_member || ' is now a manager';
end
$$;
revoke all on function grant_manager(text, text, text, integer) from public;

-- Ends every share and voids the codes as the role goes (FR-SHR-09).
create or replace function revoke_manager(p_email text)
    returns text
    language plpgsql
    security invoker
    set search_path = app, pg_temp
as
$$
declare
    v_user   uuid;
    v_member bigint;
begin
    select id, member_no into v_user, v_member from app_user where lower(email) = lower(p_email);
    if v_user is null then
        raise exception 'No account has that email';
    end if;
    update share set ended_at = now(), ended_by = 'ROLE_ENDED', updated_at = now()
    where manager_id = v_user and ended_at is null;
    -- Deleting the role deletes its codes; who joined with them stays, by manager (FR-SHR-10).
    delete from manager where user_id = v_user;
    insert into audit_event (id, user_id, actor, action, resource_type, resource_id, at)
    values (gen_random_uuid(), v_user, 'ADMIN', 'MANAGER_REVOKED', 'manager', v_user::text, now());
    return 'Member ' || v_member || ' is no longer a manager';
end
$$;
revoke all on function revoke_manager(text) from public;

-- A code's manager and ask, for someone who isn't the manager (FR-SHR-02, FR-SHR-03). Nothing comes
-- back for a voided code or a manager whose role has gone.
create or replace function manager_code_find(p_hash bytea)
    returns table (
        code_id          uuid,
        manager_id       uuid,
        display_name     text,
        title            text,
        ask_categories   text[],
        ask_body         boolean,
        signups          integer,
        signup_allowance integer
    )
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
    select c.id, m.user_id, m.display_name, m.title, c.ask_categories, c.ask_body, c.signups, m.signup_allowance
    from manager_code c
    join manager m on m.user_id = c.manager_id
    where c.code_hash = p_hash and c.voided_at is null
$$;
revoke all on function manager_code_find(bytea) from public;
grant execute on function manager_code_find(bytea) to ${app_role};

-- Lets a new account in with a manager's code (FR-SHR-02, FR-SHR-10): within the allowance, counts
-- the sign-up and records the referral. Returns the code's id, or null when it can't be used.
create or replace function manager_code_signup(p_hash bytea, p_user uuid)
    returns uuid
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
declare
    v_code    uuid;
    v_manager uuid;
begin
    if p_user is null or p_user <> current_app_user_id() then
        raise exception 'Only the new account itself can join with a code' using errcode = '42501';
    end if;
    select c.id, c.manager_id into v_code, v_manager
    from manager_code c
    join manager m on m.user_id = c.manager_id
    where c.code_hash = p_hash and c.voided_at is null and c.signups < m.signup_allowance
    for update of c;
    if v_code is null then
        return null;
    end if;
    update manager_code set signups = signups + 1, updated_at = now() where id = v_code;
    insert into referral (user_id, code_id, manager_id) values (p_user, v_code, v_manager);
    return v_code;
end
$$;
revoke all on function manager_code_signup(bytea, uuid) from public;
grant execute on function manager_code_signup(bytea, uuid) to ${app_role};

-- Makes a new account a manager when it signed up with a manager invite (FR-SHR-01).
create or replace function manager_from_invite(p_user uuid, p_name text)
    returns boolean
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    if p_user is null or p_user <> current_app_user_id() then
        raise exception 'Only the new account itself' using errcode = '42501';
    end if;
    if not exists (select 1 from invite where used_by = p_user and manager) then
        return false;
    end if;
    insert into manager (user_id, display_name) values (p_user, coalesce(nullif(trim(p_name), ''), 'Manager'))
    on conflict (user_id) do nothing;
    insert into audit_event (id, user_id, actor, action, resource_type, resource_id, at)
    values (gen_random_uuid(), p_user, 'SYSTEM', 'MANAGER_GRANTED', 'manager', p_user::text, now());
    return true;
end
$$;
revoke all on function manager_from_invite(uuid, text) from public;
grant execute on function manager_from_invite(uuid, text) to ${app_role};

-- The people sharing with the bound manager, with the name each goes by (FR-SHR-06). Only
-- preferred names: no email or other detail of the person's account.
create or replace function sharing_people()
    returns table (share_id uuid, person_id uuid, preferred_name text, private_custody boolean)
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
    select s.id, s.person_id, u.preferred_name,
           exists (select 1 from data_key_copy k where k.user_id = s.person_id)
               and not exists (select 1 from data_key_copy k where k.user_id = s.person_id and k.kind = 'KMS')
    from share s
    join app_user u on u.id = s.person_id
    where s.manager_id = current_app_user_id()
      and (s.ended_at is null or s.ended_at > now() - interval '7 days')
$$;
revoke all on function sharing_people() from public;
grant execute on function sharing_people() to ${app_role};

-- How many accounts joined with the bound manager's codes (FR-SHR-10): a count, nothing else.
create or replace function sharing_referral_count()
    returns bigint
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
    select count(*) from referral where manager_id = current_app_user_id()
$$;
revoke all on function sharing_referral_count() from public;
grant execute on function sharing_referral_count() to ${app_role};
