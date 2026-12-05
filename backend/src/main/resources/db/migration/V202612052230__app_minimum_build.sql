-- The oldest build of each app that still works with the server, set by an admin in the console
-- (SPEC FR-UPD-02, FR-ADM-20, D79). Not anyone's data: every caller may read it, since the update
-- check needs no sign-in, and only the admin console writes it. The server's own floor, in its
-- configuration, applies too: the larger of the two is the minimum.
create table app_minimum_build
(
    platform      text primary key check (platform in ('android', 'wear', 'ios')),
    minimum_build bigint      not null check (minimum_build > 0),
    set_by        uuid references app_user (id) on delete set null,
    set_at        timestamptz not null default now()
);

alter table app_minimum_build enable row level security;
create policy app_minimum_build_shared on app_minimum_build using (true) with check (true);
grant select, insert, update, delete on app_minimum_build to ${app_role};
