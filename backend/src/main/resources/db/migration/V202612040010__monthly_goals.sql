-- Goals each money month (FR-GOAL-01, FR-MON-10, FR-MON-11): a spending limit or saving each month.
alter table derived_target drop constraint derived_target_cadence_check;
alter table derived_target add constraint derived_target_cadence_check
    check (cadence in ('DAILY', 'WEEKLY', 'MONTHLY', 'BY_DATE', 'ONGOING'));
