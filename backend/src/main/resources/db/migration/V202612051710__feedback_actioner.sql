-- Who may have their reports actioned without the owner's yes (SPEC FR-ADM-19, D71). The
-- investigation fixes a problem or a Something's off note straight away only when the person who
-- sent it is an admin or holds this permission; anyone else's is reviewed, and its fix waits for the
-- owner's approval. Given and taken away only by the operator's command, like the admin role.
create table feedback_actioner (
    user_id    uuid primary key references app_user (id) on delete cascade,
    granted_at timestamptz not null default now()
);

-- The app role reaches it only through the admin_* functions below.
alter table feedback_actioner enable row level security;
revoke all on feedback_actioner from ${app_role};

create function grant_feedback_actioner(p_email text) returns text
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
    insert into feedback_actioner (user_id) values (v_user) on conflict (user_id) do nothing;
    insert into audit_event (id, user_id, actor, action, resource_type, resource_id, at)
    values (gen_random_uuid(), v_user, 'ADMIN', 'FEEDBACK_ACTIONER_GRANTED', 'feedback_actioner', v_user::text,
            now());
    return 'Member ' || v_member || '''s reports are now actioned without asking';
end
$$;

create function revoke_feedback_actioner(p_email text) returns text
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
    delete from feedback_actioner where user_id = v_user;
    insert into audit_event (id, user_id, actor, action, resource_type, resource_id, at)
    values (gen_random_uuid(), v_user, 'ADMIN', 'FEEDBACK_ACTIONER_REVOKED', 'feedback_actioner', v_user::text,
            now());
    return 'Member ' || v_member || '''s reports now wait for approval';
end
$$;

revoke all on function grant_feedback_actioner(text) from public;
revoke all on function revoke_feedback_actioner(text) from public;

-- Whether a person's reports may be actioned without asking: an admin, or someone given the
-- permission. Never a demo account, which anyone may be using.
create function feedback_actionable(p_user uuid) returns boolean
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select not coalesce((select demo from app_user where id = p_user), true)
           and (exists (select 1 from admin_grant where user_id = p_user)
        or exists (select 1 from feedback_actioner where user_id = p_user))
$$;

revoke all on function feedback_actionable(uuid) from public;

-- Problems last seen in [p_from, p_to), as before, now with whether each may be actioned.
drop function admin_problems(timestamptz, timestamptz);
create function admin_problems(p_from timestamptz, p_to timestamptz)
    returns table (
        member_no  bigint,
        is_caller  boolean,
        is_demo    boolean,
        day        date,
        kind       text,
        client     text,
        build      text,
        screen     text,
        detail     text,
        stack      text,
        count      integer,
        first_at   timestamptz,
        last_at    timestamptz,
        actionable boolean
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
        select u.member_no, u.id = current_app_user_id(), u.demo, p.day, p.kind, p.client, p.build,
               p.screen, p.detail, p.stack, p.count, p.first_at, p.last_at, feedback_actionable(u.id)
        from problem_report p
                 join app_user u on u.id = p.user_id
        where p.last_at >= p_from
          and p.last_at < p_to
        order by p.last_at desc
        limit 500;
end
$$;

revoke all on function admin_problems(timestamptz, timestamptz) from public;
grant execute on function admin_problems(timestamptz, timestamptz) to ${app_role};

-- Notes sent in [p_from, p_to), as before, now with whether each may be actioned.
drop function admin_notes(timestamptz, timestamptz);
create function admin_notes(p_from timestamptz, p_to timestamptz)
    returns table (
        user_id        uuid,
        member_no      bigint,
        is_caller      boolean,
        is_demo        boolean,
        at             timestamptz,
        client         text,
        build          text,
        screen         text,
        words          bytea,
        screenshot_ref text,
        actionable     boolean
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
        select n.user_id, u.member_no, u.id = current_app_user_id(), u.demo, n.at, n.client, n.build,
               n.screen, n.words,
               case when n.screenshot is not null and n.at >= now() - interval '30 days'
                        then n.screenshot_ref end,
               feedback_actionable(u.id)
        from feedback_note n
                 join app_user u on u.id = n.user_id
        where n.at >= p_from
          and n.at < p_to
        order by n.at desc
        limit 200;
end
$$;

revoke all on function admin_notes(timestamptz, timestamptz) from public;
grant execute on function admin_notes(timestamptz, timestamptz) to ${app_role};
