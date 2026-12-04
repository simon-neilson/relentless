-- A demo manager (SPEC FR-SHR-13): a made-up trainer among the demo profiles, whose People are
-- other demo profiles sharing with them, so the feature can be shown without anyone's real data.
--
-- Nothing the API does can give the manager role (FR-SHR-01), and a share is normally made only by
-- the person, from a code. These two functions do both, for demo accounts only: each refuses any
-- account that isn't one.

-- Makes a demo account a manager, with the name and title people see and the Manager terms agreed.
create function demo_link_manager(p_manager uuid, p_name text, p_title text, p_terms_version integer)
    returns void
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
begin
    if not coalesce((select demo from app_user where id = p_manager), false) then
        raise exception 'Only a demo account' using errcode = '42501';
    end if;
    insert into manager (user_id, display_name, title)
    values (p_manager, p_name, coalesce(p_title, ''))
    on conflict (user_id) do update set display_name = excluded.display_name, title = excluded.title;
    if not exists (select 1
                   from consent
                   where user_id = p_manager
                     and kind = 'MANAGER_TERMS'
                     and withdrawn_at is null
                     and version >= p_terms_version) then
        insert into consent (id, user_id, kind, version, granted_at)
        values (gen_random_uuid(), p_manager, 'MANAGER_TERMS', p_terms_version, now());
    end if;
end
$$;

-- Has one demo account share with a demo manager: the person's session categories with these keys
-- (one they don't have is left out), and body measurements if asked. A share already live between
-- them is kept as it is. Returns the share's id.
create function demo_share(p_person uuid, p_manager uuid, p_categories text[], p_body boolean,
                           p_consent_version integer)
    returns uuid
    language plpgsql
    security definer
    set search_path = app, pg_temp
as
$$
declare
    found uuid;
begin
    if p_person = p_manager
        or not coalesce((select demo from app_user where id = p_person), false)
        or not coalesce((select demo from app_user where id = p_manager), false)
        or not exists (select 1 from manager where user_id = p_manager) then
        raise exception 'Only between demo accounts, with a demo manager' using errcode = '42501';
    end if;
    select id into found from share where person_id = p_person and manager_id = p_manager and ended_at is null;
    if found is not null then
        return found;
    end if;
    found := gen_random_uuid();
    insert into share (id, person_id, manager_id, categories, body, started_at)
    values (found,
            p_person,
            p_manager,
            coalesce((select array_agg(id order by key)
                      from session_category
                      where user_id = p_person
                        and key = any (p_categories)), '{}'),
            p_body,
            now());
    insert into consent (id, user_id, kind, version, granted_at, share_id)
    values (gen_random_uuid(), p_person, 'SHARE', p_consent_version, now(), found);
    return found;
end
$$;

revoke all on function demo_link_manager(uuid, text, text, integer) from public;
revoke all on function demo_share(uuid, uuid, text[], boolean, integer) from public;
grant execute on function demo_link_manager(uuid, text, text, integer) to ${app_role};
grant execute on function demo_share(uuid, uuid, text[], boolean, integer) to ${app_role};
