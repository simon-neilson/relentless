-- The personal food and activity libraries and the estimate cache (FR-FOOD-05, FR-FOOD-09,
-- FR-ACT-04, SPEC §8.4, D14). Known numbers are reused instead of asking Claude again.

-- A food with nutrition per unit, so any quantity scales in code (P2).
create table food_item (
    id           uuid primary key,
    user_id      uuid        not null references app_user (id) on delete cascade,
    name         text        not null check (length(name) between 1 and 120),
    aliases      text[]      not null default '{}',
    -- PER_100G scales by grams, PER_100ML by millilitres, PER_PIECE and PER_SERVING by count.
    basis        text        not null check (basis in ('PER_100G', 'PER_100ML', 'PER_PIECE', 'PER_SERVING')),
    -- What one piece or serving is, such as "1 medium banana" or "a 250 ml cup".
    serving_note text check (length(serving_note) <= 120),
    kcal         numeric(7, 1) not null check (kcal >= 0),
    protein_g    numeric(6, 1) check (protein_g >= 0),
    carbs_g      numeric(6, 1) check (carbs_g >= 0),
    fat_g        numeric(6, 1) check (fat_g >= 0),
    sugar_g      numeric(6, 1) check (sugar_g >= 0),
    fibre_g      numeric(6, 1) check (fibre_g >= 0),
    alcohol_std  numeric(5, 2) check (alcohol_std >= 0),
    -- Where the numbers came from.
    provenance   text        not null check (provenance in ('PRECISE', 'ESTIMATED')),
    use_count    integer     not null default 0 check (use_count >= 0),
    last_used_at timestamptz,
    archived_at  timestamptz,
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now()
);
create index food_item_user_idx on food_item (user_id);

-- Foods eaten together, such as a usual breakfast.
create table meal_template (
    id           uuid primary key,
    user_id      uuid        not null references app_user (id) on delete cascade,
    name         text        not null check (length(name) between 1 and 120),
    -- Each item: a library food and a quantity, or a description with its own numbers.
    items        jsonb       not null,
    meal_slot    text check (meal_slot in ('BREAKFAST', 'LUNCH', 'DINNER', 'SNACK', 'DRINK')),
    use_count    integer     not null default 0 check (use_count >= 0),
    last_used_at timestamptz,
    archived_at  timestamptz,
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now()
);
create index meal_template_user_idx on meal_template (user_id);

-- A habitual activity with a typical burn (FR-ACT-04).
create table activity_item (
    id                   uuid primary key,
    user_id              uuid        not null references app_user (id) on delete cascade,
    name                 text        not null check (length(name) between 1 and 120),
    aliases              text[]      not null default '{}',
    type                 text        not null check (type ~ '^[a-z][a-z0-9_]{0,39}$'),
    basis                text        not null check (basis in ('PER_SESSION', 'PER_HOUR')),
    typical_active_kcal  numeric(7, 1) not null check (typical_active_kcal >= 0),
    typical_duration_min numeric(6, 1) check (typical_duration_min > 0),
    -- DEVICE: learned from watch data; CONFIRMED: from estimates the user confirmed; EDITED: typed in.
    learned_from         text        not null check (learned_from in ('DEVICE', 'CONFIRMED', 'EDITED')),
    samples              integer     not null default 1 check (samples >= 0),
    use_count            integer     not null default 0 check (use_count >= 0),
    last_used_at         timestamptz,
    archived_at          timestamptz,
    created_at           timestamptz not null default now(),
    updated_at           timestamptz not null default now()
);
create index activity_item_user_idx on activity_item (user_id);

-- Estimates the user confirmed, against the phrase they used (FR-FOOD-09).
create table estimate_cache (
    id                uuid primary key,
    user_id           uuid        not null references app_user (id) on delete cascade,
    phrase_normalised text        not null check (length(phrase_normalised) between 1 and 500),
    -- The entries logged for the phrase (EntriesApi.EntryInput, without dates).
    result            jsonb       not null,
    model             text,
    confirmed_at      timestamptz not null,
    hits              integer     not null default 0 check (hits >= 0),
    last_hit_at       timestamptz,
    created_at        timestamptz not null default now(),
    updated_at        timestamptz not null default now(),
    unique (user_id, phrase_normalised)
);

alter table food_entry
    add constraint food_entry_food_item_fk foreign key (food_item_id) references food_item (id) on delete set null;
alter table activity_entry
    add constraint activity_entry_activity_item_fk
        foreign key (activity_item_id) references activity_item (id) on delete set null;

alter table food_item enable row level security;
create policy food_item_own_rows on food_item
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table meal_template enable row level security;
create policy meal_template_own_rows on meal_template
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table activity_item enable row level security;
create policy activity_item_own_rows on activity_item
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table estimate_cache enable row level security;
create policy estimate_cache_own_rows on estimate_cache
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

-- Library items are archived rather than deleted while entries point at them; the app may delete
-- ones nothing uses.
grant select, insert, update, delete on food_item to ${app_role};
grant select, insert, update, delete on meal_template to ${app_role};
grant select, insert, update, delete on activity_item to ${app_role};
grant select, insert, update, delete on estimate_cache to ${app_role};
