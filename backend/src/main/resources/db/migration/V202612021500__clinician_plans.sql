-- A clinician's plan (FR-TRN-43): a session template can be marked as set by a clinician, with
-- who set it, when, and when it's next reviewed. Only the person changes it; the coach, the block
-- interview and the session review never propose a change to it.
alter table session_template add column set_by text check (set_by is null or length(set_by) between 1 and 80);
alter table session_template add column set_on date;
alter table session_template add column review_on date;
