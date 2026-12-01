-- The fat and muscle analysis of body photos (SPEC §4.17 FR-PHOTO-12): Claude's reading of two
-- processed photos of the same pose, or of one on its own, kept so a comparison is paid for once.
-- The reading is health data, so it's encrypted with the user's data key like the figures.

create table body_photo_analysis (
    id           uuid primary key,
    user_id      uuid        not null references app_user (id) on delete cascade,
    -- The photo analysed, and the earlier photo of the same pose it's compared with; null when the
    -- photo is read on its own. Erasing either photo's row drops the analysis; purging it is
    -- handled by the service, which deletes these rows when an image is erased for good.
    photo_id     uuid        not null references body_photo (id) on delete cascade,
    earlier_id   uuid        references body_photo (id) on delete cascade,
    -- A hash of what the reading depended on (the two photos, their pose and dates, the nearby
    -- weight and waist, the prompt's version). A different hash means it's read again.
    fingerprint  text        not null,
    -- Claude's reading as JSON, encrypted with FieldCipher.
    reading      text        not null,
    model        text        not null,
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now()
);
create unique index body_photo_analysis_pair_idx
    on body_photo_analysis (user_id, photo_id, earlier_id) nulls not distinct;
create index body_photo_analysis_earlier_idx on body_photo_analysis (earlier_id);

alter table body_photo_analysis enable row level security;
create policy body_photo_analysis_own_rows on body_photo_analysis
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on body_photo_analysis to ${app_role};
