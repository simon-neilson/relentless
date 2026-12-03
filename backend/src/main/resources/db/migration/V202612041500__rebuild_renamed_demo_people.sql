-- Two built-in demo people were renamed and changed in their persona files (FR-ACC-12): Jess became
-- Johnny, 14, and Leo became Lara. A built profile keeps what it was built with, so their accounts
-- are removed here and each is built again from its file the next time someone opens it. Only demo
-- accounts are touched: demo_delete_account deletes nothing else.

select demo_delete_account(p.live_user_id)
from demo_profile p
where p.persona in ('routines', 'year12')
  and p.live_user_id is not null;

select demo_delete_account(p.baseline_user_id)
from demo_profile p
where p.persona in ('routines', 'year12')
  and p.baseline_user_id is not null;

update demo_profile
set live_user_id       = null,
    live_fed_until     = null,
    live_origin        = null,
    baseline_user_id   = null,
    baseline_fed_until = null,
    baseline_origin    = null
where persona in ('routines', 'year12');
