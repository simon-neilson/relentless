-- Sharing with a manager, such as a personal trainer (SPEC §4.26, D62, ADR 0014).
--
-- A manager is an account the operator gives the role to. The app role can read a manager's own row
-- and change only its name and title, so nothing the API does can give the role: only a manager
-- invite (redeemed at sign-up through manager_from_invite) or the operator's grant_manager can.
--
-- A share is one person letting one manager see some areas of their record. Its row is visible to
-- both of them. Reading the person's data happens in a transaction bound to the person, after the
-- share is checked in that same transaction (FR-SHR-07).

alter table invite add column manager boolean not null default false;

create table manager (
    user_id          uuid primary key references app_user (id) on delete cascade,
    display_name     text        not null,
    title            text        not null default '',
    -- How many new accounts each of their codes may let in (FR-SHR-02).
    signup_allowance integer     not null default 20 check (signup_allowance >= 0),
    granted_at       timestamptz not null default now(),
    created_at       timestamptz not null default now(),
    updated_at       timestamptz not null default now()
);

create table manager_code (
    id             uuid primary key,
    manager_id     uuid        not null references manager (user_id) on delete cascade,
    code_hash      bytea       not null unique,
    -- The code itself, encrypted with the manager's data key (FieldCipher), so People can show it again.
    code_sealed    text        not null,
    -- The ask (FR-SHR-02): session category keys, and whether body measurements are asked for.
    ask_categories text[]      not null default '{}',
    ask_body       boolean     not null default false,
    signups        integer     not null default 0,
    voided_at      timestamptz,
    created_at     timestamptz not null default now(),
    updated_at     timestamptz not null default now()
);
create unique index manager_code_live_idx on manager_code (manager_id) where voided_at is null;

create table share (
    id             uuid primary key,
    person_id      uuid        not null references app_user (id) on delete cascade,
    manager_id     uuid        not null references app_user (id) on delete cascade,
    code_id        uuid        references manager_code (id) on delete set null,
    -- The person's own session category ids, and whether body measurements are shared (FR-SHR-05).
    categories     uuid[]      not null default '{}',
    body           boolean     not null default false,
    started_at     timestamptz not null,
    ended_at       timestamptz,
    ended_by       text check (ended_by in ('PERSON', 'MANAGER', 'ROLE_ENDED')),
    last_viewed_at timestamptz,
    created_at     timestamptz not null default now(),
    updated_at     timestamptz not null default now(),
    check (person_id <> manager_id)
);
create unique index share_live_idx on share (person_id, manager_id) where ended_at is null;
create index share_manager_idx on share (manager_id, started_at desc);

create table share_view (
    id        uuid primary key,
    share_id  uuid        not null references share (id) on delete cascade,
    page      text        not null,
    viewed_at timestamptz not null default now()
);
create index share_view_share_idx on share_view (share_id, viewed_at desc);

-- Who joined with which code (FR-SHR-10), kept for a referral program. Counts only are shown.
create table referral (
    user_id    uuid primary key references app_user (id) on delete cascade,
    code_id    uuid        references manager_code (id) on delete set null,
    manager_id uuid        references app_user (id) on delete set null,
    joined_at  timestamptz not null default now()
);

alter table consent add column share_id uuid references share (id) on delete set null;
alter table consent drop constraint consent_kind_check;
alter table consent add constraint consent_kind_check
    check (kind in ('TERMS', 'PRIVACY', 'HEALTH_DATA', 'AI_PROCESSING', 'BODY_PHOTOS', 'OWN_AI', 'SHARE',
                    'MANAGER_TERMS'));

alter table share enable row level security;
create policy share_person_or_manager on share
    using (person_id = current_app_user_id() or manager_id = current_app_user_id())
    with check (person_id = current_app_user_id() or manager_id = current_app_user_id());

alter table manager enable row level security;
-- A manager sees their own row; a person sees the managers they share with, for their name and title.
create policy manager_own_or_shared on manager for select
    using (user_id = current_app_user_id()
        or exists (select 1 from share s where s.manager_id = manager.user_id and s.person_id = current_app_user_id()));
create policy manager_own_update on manager for update
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table manager_code enable row level security;
create policy manager_code_own_rows on manager_code
    using (manager_id = current_app_user_id())
    with check (manager_id = current_app_user_id());

alter table share_view enable row level security;
create policy share_view_by_share on share_view
    using (exists (select 1 from share s where s.id = share_view.share_id))
    with check (exists (select 1 from share s where s.id = share_view.share_id));

alter table referral enable row level security;
create policy referral_own_row on referral
    using (user_id = current_app_user_id());

revoke all on manager, manager_code, share, share_view, referral from ${app_role};
grant select on manager to ${app_role};
grant update (display_name, title, updated_at) on manager to ${app_role};
grant select, insert, update on manager_code to ${app_role};
grant select, insert, update on share to ${app_role};
grant select, insert on share_view to ${app_role};
grant select on referral to ${app_role};

-- A code's manager and ask, for someone who isn't the manager (FR-SHR-02, FR-SHR-03). Nothing comes
-- back for a voided code or a manager whose role has gone.
create function manager_code_find(p_hash bytea)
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

-- Lets a new account in with a manager's code (FR-SHR-02, FR-SHR-10): within the allowance, counts
-- the sign-up and records the referral. Returns the code's id, or null when it can't be used.
create function manager_code_signup(p_hash bytea, p_user uuid)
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

-- Makes a new account a manager when it signed up with a manager invite (FR-SHR-01).
create function manager_from_invite(p_user uuid, p_name text)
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

-- The people sharing with the bound manager, with the name each goes by (FR-SHR-06). Only
-- preferred names: no email or other detail of the person's account.
create function sharing_people()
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

-- How many accounts joined with the bound manager's codes (FR-SHR-10): a count, nothing else.
create function sharing_referral_count()
    returns bigint
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
    select count(*) from referral where manager_id = current_app_user_id()
$$;

revoke all on function manager_code_find(bytea) from public;
revoke all on function manager_code_signup(bytea, uuid) from public;
revoke all on function manager_from_invite(uuid, text) from public;
revoke all on function sharing_people() from public;
revoke all on function sharing_referral_count() from public;
grant execute on function manager_code_find(bytea) to ${app_role};
grant execute on function manager_code_signup(bytea, uuid) to ${app_role};
grant execute on function manager_from_invite(uuid, text) to ${app_role};
grant execute on function sharing_people() to ${app_role};
grant execute on function sharing_referral_count() to ${app_role};

-- The operator's commands (backend README, "Managers"). Run as the owner; the app role can't.
create function grant_manager(p_email text, p_name text, p_title text, p_allowance integer default 20)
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

-- Ends every share and voids the codes as the role goes (FR-SHR-09).
create function revoke_manager(p_email text)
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

revoke all on function grant_manager(text, text, text, integer) from public;
revoke all on function revoke_manager(text) from public;
