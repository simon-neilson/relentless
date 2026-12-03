-- Budgets (SPEC FR-MON-11): one goal with many category limits. The goal itself is a target like
-- any other, reading money.budget.<id>; these rows hold its limits. A limit with no category is
-- "everything else". Limits are encrypted with the person's own key (FR-MON-15).

create table money_budget (
    id         uuid primary key,
    user_id    uuid        not null references app_user (id) on delete cascade,
    target_id  uuid        not null references derived_target (id) on delete cascade,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);
create index money_budget_user on money_budget (user_id);

create table money_budget_limit (
    id          uuid primary key,
    user_id     uuid        not null references app_user (id) on delete cascade,
    budget_id   uuid        not null references money_budget (id) on delete cascade,
    category_id uuid references money_category (id),
    limit_cents bytea       not null,
    position    integer     not null default 0,
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now()
);
create index money_budget_limit_budget on money_budget_limit (budget_id, position);

alter table money_budget enable row level security;
create policy money_budget_own_rows on money_budget
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

alter table money_budget_limit enable row level security;
create policy money_budget_limit_own_rows on money_budget_limit
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

-- A budget goes with its goal, and its limits are replaced when they change.
grant select, insert, update, delete on money_budget, money_budget_limit to ${app_role};
