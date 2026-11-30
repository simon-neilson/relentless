-- Body photos: a deleted photo's image and figures are erased for good once it has been deleted
-- for bodyPhotos.purgeAfterDays, 30 by default (SPEC §4.17 FR-PHOTO-07, §9.5). The row stays, so
-- the history still reads, but it can't be restored after this.
update app.body_photo p
set image = null, figures = null, purged_at = now()
where p.deleted_at is not null
  and p.purged_at is null
  and p.deleted_at < now() - make_interval(days => coalesce(
    (select (value #>> '{}')::int from app.setting
     where user_id = p.user_id and key = 'bodyPhotos.purgeAfterDays'), 30));
