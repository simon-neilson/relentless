-- Fat and muscle analyses of body photos: when either photo's image has been erased for good, its
-- analyses go too, since they describe the image (SPEC §4.17 FR-PHOTO-12). Runs after
-- 040_body_photo.sql, so photos purged tonight lose theirs tonight.
delete from app.body_photo_analysis a
where exists (
    select 1 from app.body_photo p
    where p.purged_at is not null
      and (p.id = a.photo_id or p.id = a.earlier_id));
