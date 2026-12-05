-- The Rest tick on each set (FR-TRN-10, D73): a block exercise's default, the session's copy of
-- it, and whether a logged set's tick was off (then it records no rest).
ALTER TABLE template_exercise ADD COLUMN rest_after boolean NOT NULL DEFAULT true;
ALTER TABLE workout_exercise ADD COLUMN rest_after boolean NOT NULL DEFAULT true;
ALTER TABLE set_entry ADD COLUMN rest_off boolean NOT NULL DEFAULT false;
