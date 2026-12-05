-- Versions on logged sets (SPEC §8.10, FR-SYNC-02, FR-SYNC-05): each change to a set raises it, and a
-- change made from an older copy (the phone, the watch and the web can all change a set) is refused
-- with 409 CHANGED_ELSEWHERE rather than written over the newer one.
alter table set_entry
    add column version bigint not null default 0;
