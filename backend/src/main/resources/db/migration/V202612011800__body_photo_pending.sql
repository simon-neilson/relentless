-- Processed body photos waiting for Save (SPEC §4.17 FR-PHOTO-03). They were held in the server's
-- memory, so a save that reached another instance, or came after a restart or deploy, found
-- nothing. Held here instead, encrypted like a saved photo, for 15 minutes. Never the original.

create table body_photo_pending (
    -- The token the preview hands the app; the row's id.
    id          uuid primary key,
    user_id     uuid        not null references app_user (id) on delete cascade,
    -- The processed PNG and its figures, encrypted as in body_photo.
    image       bytea       not null,
    figures     text        not null,
    expires_at  timestamptz not null,
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now()
);
create index body_photo_pending_user_idx on body_photo_pending (user_id);
create index body_photo_pending_expires_idx on body_photo_pending (expires_at);

alter table body_photo_pending enable row level security;
create policy body_photo_pending_own_rows on body_photo_pending
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, delete on body_photo_pending to ${app_role};
