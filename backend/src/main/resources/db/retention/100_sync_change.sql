-- What-changed notes (SPEC §8.10, FR-SYNC-04): a note whose record hasn't changed for 90 days goes,
-- deletes included. The person's counter remembers the highest number removed, so an app that last
-- looked before it is told to reload what it shows rather than miss a change. Only numbered notes
-- go: one without a number is still committing.
update app.sync_counter c
set swept_through = s.top, updated_at = now()
from (select user_id, max(seq) as top
      from app.sync_change
      where changed_at < now() - interval '90 days' and seq is not null
      group by user_id) s
where c.user_id = s.user_id and s.top > c.swept_through;

delete from app.sync_change
where changed_at < now() - interval '90 days' and seq is not null;
