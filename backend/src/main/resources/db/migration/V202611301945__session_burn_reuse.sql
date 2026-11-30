-- Reusing the coach's burn estimate for a matching session (FR-TRN-14, SPEC §5.6, D14).
--
-- With each coach estimate, what it was made from: the exercises and working sets per exercise
-- (signature), a hash of the context sections it read, the bodyweight and the volume. A later
-- session that matches takes that burn scaled by its volume instead of asking the coach again;
-- coach_kcal_from names the session it was scaled from (null when the coach estimated it).

alter table workout_session
    add column coach_kcal_signature  text check (length(coach_kcal_signature) <= 4000),
    add column coach_kcal_context    text check (length(coach_kcal_context) = 64),
    add column coach_kcal_bodyweight numeric(5, 1) check (coach_kcal_bodyweight > 0),
    add column coach_kcal_volume     numeric(10, 2) check (coach_kcal_volume >= 0),
    add column coach_kcal_from       uuid references workout_session (id) on delete set null;

create index workout_session_burn_reference
    on workout_session (user_id, coach_kcal_signature)
    where coach_kcal_from is null and coach_kcal is not null;
