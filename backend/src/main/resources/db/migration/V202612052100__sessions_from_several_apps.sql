-- Sessions of a kind (workouts, sleep) from different apps that overlap are the same session, and
-- the longer wins (SPEC FR-DEV-06, D74). The server decides, across syncs and hubs, so each
-- session's record is kept on its external_ref: one that loses is 'outranked', points at what the
-- winner became, and counts again if the winner is deleted at its source. Sealed like every health
-- value (FR-KEY-01).
alter table external_ref add column held_record bytea;
