-- Engine parameter sets (FR-ENG-04). Each distinct set of engine settings a user has had in effect
-- is recorded, so a result that names its set by hash can be traced back, and the user can switch
-- back to an earlier set. The settings themselves stay in the setting table.

create table calc_profile (
    id           uuid primary key,
    user_id      uuid        not null references app_user (id) on delete cascade,
    -- The full set, keyed by setting, as EngineParams.asSettings() writes it.
    params       jsonb       not null,
    -- EngineSettings.hash(params): the name every result records.
    params_hash  text        not null check (params_hash ~ '^[0-9a-f]{16}$'),
    label        text        not null default '' check (length(label) <= 80),
    last_used_at timestamptz not null,
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now(),
    unique (user_id, params_hash)
);

alter table calc_profile enable row level security;
create policy calc_profile_own_rows on calc_profile
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on calc_profile to ${app_role};
