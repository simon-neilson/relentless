-- A screenshot with a Something's off note (SPEC FR-ADM-16, §9.5).
--
-- The person sees the screenshot before sending and can take it out. It may show their health
-- data, so it's sealed with the server's key (ServerSealer.sealBytes), opened only for the admin
-- console's Problems page, and erased after 30 days by the nightly sweep
-- (db/retention/070_feedback_note_screenshot.sql). The console asks for one by screenshot_ref, a
-- random value that isn't the note's id or anything else that could be matched to a person.

alter table feedback_note
    add column screenshot     bytea,
    add column screenshot_ref text unique check (screenshot_ref ~ '^[A-Za-z0-9_-]{22}$');

-- Notes sent in [p_from, p_to), newest first, now with the screenshot's ref while it's kept. The
-- owner's id comes back only so the server can open the sealed words, which are bound to it; the
-- API never returns it.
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
        screenshot_ref text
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
                        then n.screenshot_ref end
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

-- One screenshot, sealed, while it's kept. The owner's id comes back only to open it.
create function admin_note_screenshot(p_ref text)
    returns table (
        user_id    uuid,
        screenshot bytea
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
        select n.user_id, n.screenshot
        from feedback_note n
        where n.screenshot_ref = p_ref
          and n.screenshot is not null
          and n.at >= now() - interval '30 days';
end
$$;

revoke all on function admin_note_screenshot(text) from public;
grant execute on function admin_note_screenshot(text) to ${app_role};
