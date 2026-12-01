-- Workouts count their whole burn, and steps count in full (SPEC §5.4, FR-TRN-14, FR-DEV-06).
-- Steps taken during a workout are no longer left out of the steps burn, and a workout no longer
-- has the resting burn over its minutes taken off: the overlap with the steps and the resting
-- burn is accepted. Nothing stored holds the steps burn, so the steps change needs no data change.

-- A device's exercise session keeps its total kcal, resting included, next to its active kcal.
-- A workout counts the total where the device gave one.
alter table external_ref add column total_kcal numeric(7, 1) check (total_kcal >= 0);

-- Sessions synced before kept only their active kcal. Read exercise from Health Connect again on
-- the next sync, as a fresh sync of that type does, and take every record as changed, so the totals
-- arrive and the workouts they belong to are worked out again.
update external_ref set version = 'refresh' where record_type = 'exercise';
update health_sync_state set change_token = null, last_synced_at = null where record_type = 'exercise';

-- The coach's estimates already hold the session's total: count it. Asking again doesn't call the
-- coach for a session whose sets haven't changed (SessionBurns.keep); it saves the total and
-- updates the session's activity entry. The basis loses the sentence about the resting part.
update workout_session
set coach_kcal_basis = regexp_replace(
        regexp_replace(
            coach_kcal_basis,
            ', less [0-9]+ resting \(already in your resting burn\): [0-9]+ active\.',
            '.'),
        ', [0-9]+ of it active\.',
        '.'),
    kcal_stale = true
where coach_total_kcal is not null;
