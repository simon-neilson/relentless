-- Raw heart-rate samples: kept for sync.hrRawRetentionDays, 30 by default (SPEC §9.5). Sync also
-- trims them, but only for users who still sync.
delete from app.hr_sample s
where s.at < now() - make_interval(days => coalesce(
    (select (value #>> '{}')::int from app.setting
     where user_id = s.user_id and key = 'sync.hrRawRetentionDays'), 30));
-- The same for a day of samples (D68): kept while its day is inside the period, so up to a day
-- more; none at all when the period is 0.
delete from app.hr_sample_day s
using (select u.id as user_id, coalesce(
           (select (value #>> '{}')::int from app.setting
            where user_id = u.id and key = 'sync.hrRawRetentionDays'), 30) as days
       from app.app_user u) k
where k.user_id = s.user_id
  and (k.days = 0 or s.date < (now() - make_interval(days => k.days))::date);
