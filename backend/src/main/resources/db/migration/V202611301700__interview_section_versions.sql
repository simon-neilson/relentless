-- The guided interview saves and activates its section straight away (FR-INT-06), so a version
-- can now come from the interview as well as from the user or an approved coach proposal.
alter table context_section_version
    drop constraint context_section_version_changed_by_check;
alter table context_section_version
    add constraint context_section_version_changed_by_check
        check (changed_by in ('USER', 'COACH_APPROVED', 'INTERVIEW'));
