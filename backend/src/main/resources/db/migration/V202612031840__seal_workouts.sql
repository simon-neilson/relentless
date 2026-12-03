-- Workout sessions, their exercises and their sets are encrypted with the person's own data key
-- (SPEC FR-KEY-01), as entries are (V202612031720): bytea, starting with 0 (not yet encrypted) or 1
-- (encrypted). The entities check what the database checked. Ids, times, statuses and the weight
-- rule (the exercise's, not the person's) stay readable.

alter table workout_session
    drop constraint if exists workout_session_name_check,
    drop constraint if exists workout_session_active_kcal_check,
    drop constraint if exists workout_session_notes_check,
    drop constraint if exists workout_session_watch_kcal_check,
    drop constraint if exists workout_session_coach_kcal_check,
    drop constraint if exists workout_session_coach_total_kcal_check,
    drop constraint if exists workout_session_coach_kcal_basis_check,
    drop constraint if exists workout_session_coach_kcal_signature_check,
    drop constraint if exists workout_session_coach_kcal_context_check,
    drop constraint if exists workout_session_coach_kcal_bodyweight_check,
    drop constraint if exists workout_session_coach_kcal_volume_check;

-- Matching an earlier estimate is done in the app now: encrypted signatures never compare equal.
drop index if exists workout_session_burn_reference;

alter table workout_session alter column notes drop default;

alter table workout_session
    alter column name type bytea using '\x00'::bytea || convert_to(name, 'UTF8'),
    alter column volume type bytea using '\x00'::bytea || convert_to(volume::text, 'UTF8'),
    alter column previous_volume type bytea using '\x00'::bytea || convert_to(previous_volume::text, 'UTF8'),
    alter column active_kcal type bytea using '\x00'::bytea || convert_to(active_kcal::text, 'UTF8'),
    alter column notes type bytea using '\x00'::bytea || convert_to(notes, 'UTF8'),
    alter column watch_kcal type bytea using '\x00'::bytea || convert_to(watch_kcal::text, 'UTF8'),
    alter column coach_kcal type bytea using '\x00'::bytea || convert_to(coach_kcal::text, 'UTF8'),
    alter column coach_total_kcal type bytea using '\x00'::bytea || convert_to(coach_total_kcal::text, 'UTF8'),
    alter column coach_kcal_basis type bytea using '\x00'::bytea || convert_to(coach_kcal_basis, 'UTF8'),
    alter column coach_kcal_signature type bytea using '\x00'::bytea || convert_to(coach_kcal_signature, 'UTF8'),
    alter column coach_kcal_context type bytea using '\x00'::bytea || convert_to(coach_kcal_context, 'UTF8'),
    alter column coach_kcal_bodyweight type bytea
        using '\x00'::bytea || convert_to(coach_kcal_bodyweight::text, 'UTF8'),
    alter column coach_kcal_volume type bytea using '\x00'::bytea || convert_to(coach_kcal_volume::text, 'UTF8');

alter table workout_exercise
    drop constraint if exists workout_exercise_planned_sets_check,
    drop constraint if exists workout_exercise_rep_min_check,
    drop constraint if exists workout_exercise_rep_max_check,
    drop constraint if exists workout_exercise_rest_s_check,
    drop constraint if exists workout_exercise_check;

alter table workout_exercise
    alter column planned_sets type bytea using '\x00'::bytea || convert_to(planned_sets::text, 'UTF8'),
    alter column rep_min type bytea using '\x00'::bytea || convert_to(rep_min::text, 'UTF8'),
    alter column rep_max type bytea using '\x00'::bytea || convert_to(rep_max::text, 'UTF8'),
    alter column rest_s type bytea using '\x00'::bytea || convert_to(rest_s::text, 'UTF8');

alter table set_entry
    drop constraint if exists set_entry_load_entered_check,
    drop constraint if exists set_entry_load_counted_check,
    drop constraint if exists set_entry_reps_check,
    drop constraint if exists set_entry_rpe_check,
    drop constraint if exists set_entry_rest_s_actual_check,
    drop constraint if exists set_entry_notes_check,
    drop constraint if exists set_entry_duration_s_check,
    drop constraint if exists set_entry_distance_m_check,
    drop constraint if exists set_entry_count_check;

alter table set_entry alter column notes drop default;

alter table set_entry
    alter column load_entered type bytea using '\x00'::bytea || convert_to(load_entered::text, 'UTF8'),
    alter column load_counted type bytea using '\x00'::bytea || convert_to(load_counted::text, 'UTF8'),
    alter column bodyweight_used type bytea using '\x00'::bytea || convert_to(bodyweight_used::text, 'UTF8'),
    alter column reps type bytea using '\x00'::bytea || convert_to(reps::text, 'UTF8'),
    alter column rpe type bytea using '\x00'::bytea || convert_to(rpe::text, 'UTF8'),
    alter column suggested_load type bytea using '\x00'::bytea || convert_to(suggested_load::text, 'UTF8'),
    alter column suggested_reps type bytea using '\x00'::bytea || convert_to(suggested_reps::text, 'UTF8'),
    alter column rest_s_actual type bytea using '\x00'::bytea || convert_to(rest_s_actual::text, 'UTF8'),
    alter column notes type bytea using '\x00'::bytea || convert_to(notes, 'UTF8'),
    alter column duration_s type bytea using '\x00'::bytea || convert_to(duration_s::text, 'UTF8'),
    alter column distance_m type bytea using '\x00'::bytea || convert_to(distance_m::text, 'UTF8'),
    alter column count type bytea using '\x00'::bytea || convert_to(count::text, 'UTF8'),
    alter column value type bytea using '\x00'::bytea || convert_to(value::text, 'UTF8');
