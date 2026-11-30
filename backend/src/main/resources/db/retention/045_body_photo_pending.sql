-- Processed body photos never saved: the app drops each one when it's saved or its 15 minutes are
-- up and the person processes another, and this catches the rest (SPEC §4.17 FR-PHOTO-03).
delete from app.body_photo_pending p
where p.expires_at < now();
