-- Sharing follow-ups (SPEC FR-SHR-01, FR-SHR-06).
--
-- A manager who doesn't use Relentless for themselves picks "I'm here for the people I look after":
-- they skip their own health consents and setup and land on People. "Use Relentless for yourself"
-- turns it off again.
alter table manager add column manager_only boolean not null default false;
grant update (manager_only) on manager to ${app_role};

-- The manager's own label for a person, encrypted with the manager's data key (FieldCipher), so
-- only the manager's requests can read it. The person's endpoints never return it.
alter table share add column label text;
