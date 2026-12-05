-- The Relentless watch app's own measure of a session (SPEC FR-WATCH-08): its burn, kept apart from
-- the burn other devices measured so taking one off leaves the other, and the heart rate over the
-- session and over each set. Sealed with the person's key, as the rest of a session is
-- (V202612031840): bytea, starting with 0 (not yet encrypted) or 1 (encrypted).

alter table workout_session
    add column wear_kcal bytea,
    add column heart_rate_avg bytea,
    add column heart_rate_max bytea;

alter table set_entry
    add column heart_rate_avg bytea,
    add column heart_rate_max bytea;
