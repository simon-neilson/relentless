-- The admin console's access and labels (SPEC §4.22, FR-ADM-01 to FR-ADM-03, D46).
--
-- The admin role lives in admin_grant. The app role can only read its own row there, so nothing the
-- API does can give the role: only the operator can, by running grant_admin or revoke_admin as the
-- owner. Cross-user figures come only from the admin_* functions below, which run as the owner
-- (so they see every account), check that the caller holds the role, and return nothing but counts,
-- tokens, durations and costs, by label (FR-ADM-02).

-- A label for each account, Member 1, Member 2 … in the order they joined. Never reused: a deleted
-- account's number goes with it, and the sequence only moves on.
alter table app_user add column member_no bigint;
update app_user u
set member_no = r.n
from (select id, row_number() over (order by created_at, id) as n from app_user) r
where u.id = r.id;
create sequence app_user_member_no_seq;
select setval('app_user_member_no_seq', coalesce((select max(member_no) from app_user), 0) + 1, false);
alter table app_user alter column member_no set default nextval('app_user_member_no_seq');
alter table app_user alter column member_no set not null;
alter table app_user add constraint app_user_member_no_key unique (member_no);
grant usage, select on sequence app_user_member_no_seq to ${app_role};

-- Who holds the admin role. Taking it away deletes the row, and the audit keeps the history.
create table admin_grant (
    user_id    uuid primary key references app_user (id) on delete cascade,
    granted_at timestamptz not null default now()
);

alter table admin_grant enable row level security;
create policy admin_grant_own_row on admin_grant
    using (user_id = current_app_user_id());

revoke all on admin_grant from ${app_role};
grant select on admin_grant to ${app_role};

-- The operator's commands (backend README, "The admin role"). Run as the owner; the app role can't
-- execute them.
create function grant_admin(p_email text) returns text
    language plpgsql
    security invoker
    set search_path = app, pg_temp
as
$$
declare
    v_user uuid;
    v_member bigint;
begin
    select id, member_no into v_user, v_member from app_user where lower(email) = lower(p_email);
    if v_user is null then
        raise exception 'No account has that email';
    end if;
    insert into admin_grant (user_id) values (v_user) on conflict (user_id) do nothing;
    insert into audit_event (id, user_id, actor, action, resource_type, resource_id, at)
    values (gen_random_uuid(), v_user, 'ADMIN', 'ADMIN_GRANTED', 'admin_grant', v_user::text, now());
    return 'Member ' || v_member || ' is now an admin';
end
$$;

create function revoke_admin(p_email text) returns text
    language plpgsql
    security invoker
    set search_path = app, pg_temp
as
$$
declare
    v_user uuid;
    v_member bigint;
begin
    select id, member_no into v_user, v_member from app_user where lower(email) = lower(p_email);
    if v_user is null then
        raise exception 'No account has that email';
    end if;
    delete from admin_grant where user_id = v_user;
    insert into audit_event (id, user_id, actor, action, resource_type, resource_id, at)
    values (gen_random_uuid(), v_user, 'ADMIN', 'ADMIN_REVOKED', 'admin_grant', v_user::text, now());
    return 'Member ' || v_member || ' is no longer an admin';
end
$$;

revoke all on function grant_admin(text) from public;
revoke all on function revoke_admin(text) from public;

-- Fails unless the account bound to this transaction (RowLevelSecurity.bindUser) holds the role.
-- Every admin_* function calls it first, so the database refuses a non-admin even if the API's own
-- check were missing.
create function admin_require_caller() returns void
    language plpgsql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
begin
    if current_app_user_id() is null
        or not exists (select 1 from admin_grant where user_id = current_app_user_id()) then
        raise exception 'Not an admin' using errcode = '42501';
    end if;
end
$$;

revoke all on function admin_require_caller() from public;

-- Every AI call in [p_from, p_to), one row each, with nothing that says who or what: the person's
-- label, their own calendar day, the agent (task), the model, tokens, cost, latency and outcome.
-- No ids, no conversation, no text.
create function admin_ai_calls(p_from timestamptz, p_to timestamptz)
    returns table (
        member_no          bigint,
        is_caller          boolean,
        day                date,
        task               text,
        model              text,
        input_tokens       bigint,
        output_tokens      bigint,
        cache_read_tokens  bigint,
        cache_write_tokens bigint,
        cost_aud           numeric,
        latency_ms         bigint,
        escalated          boolean,
        refused            boolean,
        estimates_reused   integer
    )
    language plpgsql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
begin
    perform admin_require_caller();
    return query
        select u.member_no,
               u.id = current_app_user_id(),
               (e.at at time zone u.timezone)::date,
               e.task,
               e.model,
               e.input_tokens,
               e.output_tokens,
               e.cache_read_tokens,
               e.cache_write_tokens,
               e.est_cost_aud,
               e.latency_ms,
               e.escalated,
               coalesce(e.stop_reason = 'refusal', false),
               e.estimates_reused
        from usage_ledger e
                 join app_user u on u.id = e.user_id
        where e.at >= p_from
          and e.at < p_to;
end
$$;

revoke all on function admin_ai_calls(timestamptz, timestamptz) from public;
grant execute on function admin_ai_calls(timestamptz, timestamptz) to ${app_role};
