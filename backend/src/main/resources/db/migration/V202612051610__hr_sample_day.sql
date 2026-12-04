-- Raw heart-rate samples, one row per person per day (D68). A row per sample cost about 177 bytes to
-- keep a two-digit reading, at 1,000 to 5,000 a day from a watch. A day's samples are now one sealed
-- value (times and readings, compressed before they're encrypted), about 2 to 3 bytes a sample.
-- The day is the samples' UTC date; the first and last sample times stay readable, as hr_sample's
-- times were. Old rows in hr_sample are read alongside until its 30-day window empties it.
create table hr_sample_day (
    user_id    uuid        not null references app_user (id) on delete cascade,
    date       date        not null,
    samples    bytea       not null,
    first_at   timestamptz not null,
    last_at    timestamptz not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    primary key (user_id, date)
);

alter table hr_sample_day enable row level security;
create policy hr_sample_day_own_rows on hr_sample_day
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on hr_sample_day to ${app_role};
