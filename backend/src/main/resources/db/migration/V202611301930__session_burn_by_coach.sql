-- Gym session burns estimated by the coach from the sets (FR-TRN-14, SPEC §5.6).
--
-- A session keeps both figures it can have: the overlapping watch session's and the coach's
-- estimate from its sets, reps, loads and timing. The larger one counts (active_kcal, with
-- kcal_source naming which). kcal_stale: the sets changed since the coach's estimate, so it's
-- asked for again.

alter table workout_session drop constraint workout_session_kcal_source_check;
alter table workout_session
    add constraint workout_session_kcal_source_check
        check (kcal_source in ('WATCH', 'COACH', 'LEARNED', 'DEFAULT'));

alter table workout_session
    add column watch_kcal integer check (watch_kcal >= 0),
    add column coach_kcal integer check (coach_kcal >= 0),
    add column coach_kcal_basis text check (length(coach_kcal_basis) <= 500),
    add column kcal_stale boolean not null default false;

update workout_session set watch_kcal = active_kcal where kcal_source = 'WATCH';
