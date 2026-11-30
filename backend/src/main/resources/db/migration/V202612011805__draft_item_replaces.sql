-- Readings an imported item replaces (FR-BACK-06): when the item is saved, each is excluded by an
-- override in the same change, so one undo brings them back. Entry ids, comma-separated.
alter table draft_item add column replaces text check (length(replaces) <= 400);
