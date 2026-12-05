-- The demo profiles are replaced by a personal trainer and five of their clients (FR-ACC-12, D58 as
-- amended 5 December 2026). Every demo profile there was, built-in or saved by an admin, goes with
-- its accounts; the new ones are added from their persona files when the server starts and built the
-- first time someone opens them. Only demo accounts are touched: demo_delete_account deletes nothing
-- else.

select demo_delete_account(p.live_user_id)
from demo_profile p
where p.live_user_id is not null;

select demo_delete_account(p.baseline_user_id)
from demo_profile p
where p.baseline_user_id is not null;

delete from demo_profile;
