-- Apple Health as a second hub beside Health Connect (SPEC FR-DEV-11, FR-DEV-12, D32).
--
-- Each hub keeps its own sync state and change tokens, so syncing an iPhone never resets an
-- Android phone's place, or the other way round. Its records keep their own dedupe keys
-- (external_ref.source is already the hub). Entries it brings in have source APPLE_HEALTH, a device
-- source like HEALTH_CONNECT.

alter table health_sync_state
    add column hub text not null default 'health_connect' check (hub in ('health_connect', 'apple_health')),
    drop constraint health_sync_state_user_id_record_type_key,
    add constraint health_sync_state_user_hub_type_key unique (user_id, hub, record_type);

alter table sleep_session drop constraint sleep_session_source_check;
alter table sleep_session add constraint sleep_session_source_check
    check (source in ('health_connect', 'apple_health'));

alter table food_entry drop constraint food_entry_source_check;
alter table food_entry add constraint food_entry_source_check
    check (source in ('CHAT', 'PHOTO', 'FORM', 'IMPORT', 'BACKFILL', 'ESTIMATE', 'HEALTH_CONNECT', 'APPLE_HEALTH',
                      'WORKOUT', 'SOURCE'));

alter table activity_entry drop constraint activity_entry_source_check;
alter table activity_entry add constraint activity_entry_source_check
    check (source in ('CHAT', 'PHOTO', 'FORM', 'IMPORT', 'BACKFILL', 'ESTIMATE', 'HEALTH_CONNECT', 'APPLE_HEALTH',
                      'WORKOUT', 'SOURCE'));

alter table measurement drop constraint measurement_source_check;
alter table measurement add constraint measurement_source_check
    check (source in ('CHAT', 'PHOTO', 'FORM', 'IMPORT', 'BACKFILL', 'ESTIMATE', 'HEALTH_CONNECT', 'APPLE_HEALTH',
                      'WORKOUT', 'SOURCE'));

-- Each hub's own totals for a day (FR-DEV-12). The day keeps one device activity entry, whose
-- figures are the larger of the hubs' for each metric, with the hourly steps of the hub whose steps
-- won. A hub's totals are kept here so the day can be worked out again when either hub's change,
-- or one is disconnected. The totals are a health value, sealed with the person's key.
create table device_day_hub (
    id         uuid primary key,
    user_id    uuid        not null references app_user (id) on delete cascade,
    hub        text        not null check (hub in ('health_connect', 'apple_health')),
    date       date        not null,
    -- {"steps": 8123, "totalKcal": 2510.0, "activeKcal": 612.0, "activeMethod": "...",
    --  "distanceM": 6120.5, "floors": 9.0, "stepsByHour": [...24], "asOf": "...", "origins": "..."}
    totals     bytea       not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    unique (user_id, hub, date)
);

alter table device_day_hub enable row level security;
create policy device_day_hub_own_rows on device_day_hub
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on device_day_hub to ${app_role};
