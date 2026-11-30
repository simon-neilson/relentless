-- The nutritionist's estimates, kept per food and per unit (SPEC FR-FOOD-09), so the same food in
-- any amount is scaled by the app instead of being estimated again: half, double, 300 g instead of
-- 200 g. Nutrition is per one unit of the basis: per gram, per millilitre, or per one of a count
-- unit such as a cup or a piece.
create table food_estimate (
    id              uuid primary key,
    user_id         uuid          not null references app_user (id) on delete cascade,
    food_normalised text          not null check (length(food_normalised) between 1 and 200),
    -- g, ml, or a count unit such as cup, piece or serving.
    basis           text          not null check (length(basis) between 1 and 30),
    description     text          not null check (length(description) between 1 and 200),
    protein_g       numeric(14,6) not null check (protein_g >= 0),
    carbs_g         numeric(14,6) not null check (carbs_g >= 0),
    fat_g           numeric(14,6) not null check (fat_g >= 0),
    sugar_g         numeric(14,6) not null check (sugar_g >= 0),
    fibre_g         numeric(14,6) not null check (fibre_g >= 0),
    alcohol_std     numeric(14,6) not null check (alcohol_std >= 0),
    confidence      numeric(3,2)  check (confidence between 0 and 1),
    assumptions     jsonb         not null default '[]',
    model           text          not null,
    hits            integer       not null default 0 check (hits >= 0),
    last_hit_at     timestamptz,
    created_at      timestamptz   not null default now(),
    updated_at      timestamptz   not null default now(),
    unique (user_id, food_normalised, basis)
);

alter table food_estimate enable row level security;
create policy food_estimate_own_rows on food_estimate
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on food_estimate to ${app_role};
