-- What a person chose about a metric (SPEC §4.28): ignoring a Late one until newer data of it
-- arrives (FR-MET-04), and marking a key metric I don't track this (FR-MET-05). The metric is a
-- stats metric's name, such as sleep.duration; no values are kept.
create table metric_choice (
    user_id         uuid        not null references app_user (id) on delete cascade,
    metric          text        not null check (metric ~ '^[a-z][a-zA-Z0-9_.]{0,119}$'),
    -- Ignored while its newest day is on or before this; newer data ends it by itself.
    ignored_through date,
    not_tracked     boolean     not null default false,
    created_at      timestamptz not null default now(),
    updated_at      timestamptz not null default now(),
    primary key (user_id, metric)
);

alter table metric_choice enable row level security;
create policy metric_choice_own_rows on metric_choice
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on metric_choice to ${app_role};
