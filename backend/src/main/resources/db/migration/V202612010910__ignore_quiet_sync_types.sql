-- A quiet data type the user chose to ignore until it's back (FR-DEV-07): the end of its newest
-- record when they did. It's ignored only while no newer record of the type arrives, so nothing
-- has to clear it: newer data ends it.
alter table health_sync_state add column ignored_through timestamptz;
