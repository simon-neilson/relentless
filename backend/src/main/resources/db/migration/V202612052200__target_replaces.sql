-- A proposed target can stand for a change to one already confirmed (FR-CTX-06, D78): confirming
-- it updates that target in place, so the goal keeps its history, order and milestones.
alter table derived_target
    add column replaces_id uuid references derived_target (id) on delete cascade;
