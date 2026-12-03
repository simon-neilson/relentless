-- A person's settings are encrypted with their own data key (SPEC FR-KEY-01): what they changed
-- can say a lot, such as a starting burn or how the engine treats their weight. sealed_value holds
-- it as bytea, starting with 0 (not yet encrypted) or 1 (encrypted).
--
-- A few stay readable in value, because work that runs without the person's key reads them: the
-- nightly retention rules (db/retention) read how long raw heart-rate samples, deleted body photos
-- and block interviews are kept, and the admin console reads the AI budget. They're periods and a
-- spend cap, and say nothing of the person's health. Setting.READABLE lists the same keys.

alter table setting add column sealed_value bytea;
alter table setting alter column value drop not null;
update setting
set sealed_value = '\x00'::bytea || convert_to(value::text, 'UTF8'),
    value = null
where key not in ('ai.monthlyBudgetAud', 'sync.hrRawRetentionDays', 'bodyPhotos.purgeAfterDays',
                  'conversations.retentionMonths');
alter table setting
    add constraint setting_one_value check ((value is null) <> (sealed_value is null)),
    add constraint setting_readable_value check (
        value is null
        or key in ('ai.monthlyBudgetAud', 'sync.hrRawRetentionDays', 'bodyPhotos.purgeAfterDays',
                   'conversations.retentionMonths'));
