-- A set records what its exercise says (SPEC FR-TRN-40): a weight, reps, a time, a distance, a count,
-- a number with a unit of its own, or only that it was done. Exercises so far are weight and reps.

alter table exercise add column records text[] not null default '{weight,reps}'
    check (records <@ array['weight', 'reps', 'time', 'distance', 'count', 'number', 'done']::text[]
           and cardinality(records) between 1 and 7);
-- The unit of a number it records, such as a score or a level.
alter table exercise add column unit text check (length(unit) <= 20);

-- A set that records neither a weight nor reps has neither.
alter table set_entry alter column load_entered drop not null;
alter table set_entry alter column load_counted drop not null;
alter table set_entry alter column reps drop not null;
alter table set_entry add column duration_s integer check (duration_s between 0 and 86400);
alter table set_entry add column distance_m numeric(9, 1) check (distance_m between 0 and 1000000);
alter table set_entry add column count integer check (count between 0 and 100000);
alter table set_entry add column value numeric(10, 2);

-- What a set of the exercise aims for, where it records a time, a distance or a count.
alter table template_exercise add column duration_s integer check (duration_s between 1 and 86400);
alter table template_exercise add column distance_m numeric(9, 1) check (distance_m > 0 and distance_m <= 1000000);
alter table template_exercise add column count integer check (count between 1 and 100000);
-- The limit of 1 to 6 sets is for weight and reps (D19), which the service keeps.
alter table template_exercise drop constraint if exists template_exercise_sets_check;
alter table template_exercise add constraint template_exercise_sets_check check (sets between 1 and 30);
