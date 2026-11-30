-- Body progress photos (SPEC §4.17, D28). Only the processed image is stored, never the original.
-- The image and its figures are encrypted with the user's data key (FieldCipher), like the
-- sensitive health class (§9.2). The history keeps a photo's details, never its image.

alter table consent drop constraint consent_kind_check;
alter table consent add constraint consent_kind_check
    check (kind in ('TERMS', 'PRIVACY', 'HEALTH_DATA', 'AI_PROCESSING', 'BODY_PHOTOS'));

create table body_photo (
    id           uuid primary key,
    user_id      uuid        not null references app_user (id) on delete cascade,
    occurred_on  date        not null,
    occurred_at  timestamptz,
    pose         text        not null check (pose in ('FRONT', 'SIDE', 'BACK')),
    note         text check (length(note) <= 500),
    -- The processed PNG, encrypted: a 12-byte nonce then AES-GCM ciphertext. Null once purged.
    image        bytea,
    -- The figures as JSON, encrypted with FieldCipher. Null once purged.
    figures      text,
    -- When the image and figures were erased for good (FR-PHOTO-07). The row stays for the history.
    purged_at    timestamptz,
    deleted_at   timestamptz,
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now(),
    check ((purged_at is null) = (image is not null))
);
create index body_photo_user_day_idx on body_photo (user_id, occurred_on);
create index body_photo_deleted_idx on body_photo (deleted_at) where deleted_at is not null and purged_at is null;

alter table body_photo enable row level security;
create policy body_photo_own_rows on body_photo
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update on body_photo to ${app_role};
