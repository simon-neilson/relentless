-- New accounts start with an A$10 monthly AI budget (FR-SET-04, 3 Dec 2026; was A$80). Accounts
-- that existed before the change keep the old default, unless they had set their own.
insert into setting (id, user_id, key, value)
select gen_random_uuid(), u.id, 'ai.monthlyBudgetAud', '80'::jsonb
from app_user u
where not exists (select 1 from setting s where s.user_id = u.id and s.key = 'ai.monthlyBudgetAud');
