-- Raw heart-rate samples: kept for sync.hrRawRetentionDays, 30 by default (SPEC §9.5). Sync also
-- trims them, but only for users who still sync.
delete from app.hr_sample s
where s.at < now() - make_interval(days => coalesce(
    (select (value #>> '{}')::int from app.setting
     where user_id = s.user_id and key = 'sync.hrRawRetentionDays'), 30));
