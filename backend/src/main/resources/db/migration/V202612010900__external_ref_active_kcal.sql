-- A watch exercise session's active calories, kept on its external_ref (FR-DEV-06). Its own
-- activity entry leaves them out, because the day's device total already counts them. A workout
-- that finishes after the session synced takes the session over, with these calories.
alter table external_ref add column active_kcal numeric(7, 1) check (active_kcal >= 0);
