-- Your categories in the menu, and your main type (SPEC FR-TRN-46, D48). Nothing here names a
-- category or a type. A person with no position set on any category hasn't arranged the menu, and
-- it follows what they do: the categories they've had a session in lately.
alter table session_category add column menu_position integer check (menu_position >= 0);
-- Taken out of the menu, so it doesn't join it again by itself.
alter table session_category add column menu_hidden boolean not null default false;
-- The type a new session in it starts as: the first ticked in it in setup, or chosen later.
alter table session_category add column main_type_id uuid references session_type (id) on delete set null;
