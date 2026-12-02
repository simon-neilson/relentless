-- Today's Metrics card tiles in order (FR-TRD-09): a JSON array of stats metric names, such as
-- ["measurement.weight", "activity.steps"]. Null means the defaults, worked out from the cards.
alter table today_layout add column metrics jsonb;
