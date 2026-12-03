-- Your rules for categorising money records (SPEC FR-MON-05): "anything from this payee is Eating
-- out", matched by code on the cleaned description, optionally an amount range and an account. The
-- text and amounts are encrypted with the person's own key (FR-MON-15); rules are tried in order.

create table money_rule (
    id          uuid primary key,
    user_id     uuid        not null references app_user (id) on delete cascade,
    position    integer     not null default 0,
    match_text  bytea       not null,
    min_cents   bytea,
    max_cents   bytea,
    account_id  uuid references money_account (id),
    category_id uuid        not null references money_category (id),
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now()
);
create index money_rule_user on money_rule (user_id, position);

alter table money_rule enable row level security;
create policy money_rule_own_rows on money_rule
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

-- A rule is the person's own setting, so removing one removes it.
grant select, insert, update, delete on money_rule to ${app_role};
