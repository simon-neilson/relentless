-- Plates and warm-ups (SPEC FR-TRN-20, D65). The bar an exercise is loaded on, in the unit it was
-- set in, for the plate calculator; null until set. Like the exercise's other figures, it's sealed
-- with the person's key (FR-KEY-01), and its unit stays readable.
alter table exercise
    add column bar_load bytea,
    add column bar_load_unit text not null default 'KG' check (bar_load_unit in ('KG', 'LB'));

-- How many of a session's sets for an exercise are warm-ups planned before its working sets, so
-- they're shown and logged as warm-ups and the working sets still line up with last time's. Null
-- is none. Sealed like the planned number of sets.
alter table workout_exercise
    add column warmup_sets bytea;
