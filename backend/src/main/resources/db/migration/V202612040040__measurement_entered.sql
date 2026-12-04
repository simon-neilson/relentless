-- A reading typed in another unit than its type's own keeps the figure and unit as typed, such as a
-- weigh-in in lb (FR-MEAS-02, D63). The value stays in the type's unit. The figure is a health value,
-- sealed with the person's key like the value itself.
alter table measurement
    add column entered_num  bytea,
    add column entered_unit varchar(8);
