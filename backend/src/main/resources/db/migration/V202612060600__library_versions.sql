-- Versions on library items (SPEC §8.10, FR-SYNC-02, FR-SYNC-05): a food, meal or habitual activity
-- can be changed from the phone and the web, so each carries a version, and a change or removal made
-- from an older copy is refused with 409 CHANGED_ELSEWHERE rather than written over the newer one.
--
-- The app raises it on a person's change, on archiving and when an activity learns its typical
-- burn, not when an item is logged: logging only counts uses, and shouldn't make another device's
-- edit look stale.
alter table food_item
    add column version bigint not null default 0;
alter table meal_template
    add column version bigint not null default 0;
alter table activity_item
    add column version bigint not null default 0;
