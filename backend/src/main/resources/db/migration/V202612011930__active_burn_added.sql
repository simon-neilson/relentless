-- Active burn adds its parts (SPEC §5.4, FR-DEV-06): steps outside sessions, plus gym sessions,
-- plus other activity, with the devices' own all-day figure as a floor.

-- The coach now estimates a gym session's total burn, resting included (FR-TRN-14). coach_kcal
-- stays the active part, total less the resting burn over the session's minutes, which is what
-- the day's active burn adds.
alter table workout_session
    add column coach_total_kcal integer check (coach_total_kcal >= 0);

-- Earlier estimates were active kcal only, by the old method: ask the coach again. Similar
-- sessions then reuse the new estimates, scaled by volume.
update workout_session set kcal_stale = true where coach_kcal is not null;

-- Everyone moves to the new way of adding up active burn, and to the corrected steps rate
-- (0.00038 kcal per step per kg, from 0.0005). A choice made before was between the old ways.
delete from setting where key in ('activity.activeKcalSource', 'activity.kcalPerStepPerKg');
