-- Sleep, heart rate and hourly steps are encrypted with the person's own data key (SPEC FR-KEY-01),
-- as entries are (V202612031720): bytea, starting with 0 (not yet encrypted) or 1 (encrypted). The
-- entities, and HrSamples for raw samples, check what the database checked. Times and dates stay
-- readable: they find rows, and a raw sample's time is its key and what the retention sweep reads.

alter table hr_daily
    drop constraint if exists hr_daily_min_bpm_check,
    drop constraint if exists hr_daily_avg_bpm_check,
    drop constraint if exists hr_daily_max_bpm_check,
    drop constraint if exists hr_daily_resting_bpm_check,
    drop constraint if exists hr_daily_samples_count_check;

alter table hr_daily alter column samples_count drop default;

alter table hr_daily
    alter column min_bpm type bytea using '\x00'::bytea || convert_to(min_bpm::text, 'UTF8'),
    alter column avg_bpm type bytea using '\x00'::bytea || convert_to(avg_bpm::text, 'UTF8'),
    alter column max_bpm type bytea using '\x00'::bytea || convert_to(max_bpm::text, 'UTF8'),
    alter column resting_bpm type bytea using '\x00'::bytea || convert_to(resting_bpm::text, 'UTF8'),
    alter column samples_count type bytea using '\x00'::bytea || convert_to(samples_count::text, 'UTF8');

-- None yet, waiting to be encrypted.
alter table hr_daily alter column samples_count set default '\x0030'::bytea;

alter table hr_sample drop constraint if exists hr_sample_bpm_check;
alter table hr_sample alter column bpm type bytea using '\x00'::bytea || convert_to(bpm::text, 'UTF8');

alter table sleep_session drop constraint if exists sleep_session_device_check;
alter table sleep_session alter column stages drop default;

alter table sleep_session
    alter column stages type bytea using '\x00'::bytea || convert_to(stages::text, 'UTF8'),
    alter column device type bytea using '\x00'::bytea || convert_to(device, 'UTF8');

-- No stages yet, waiting to be encrypted.
alter table sleep_session alter column stages set default '\x005b5d'::bytea;

alter table steps_by_hour drop constraint if exists steps_by_hour_hours_check;
alter table steps_by_hour
    alter column hours type bytea using '\x00'::bytea || convert_to(hours::text, 'UTF8');
