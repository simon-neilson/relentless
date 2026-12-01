-- Block interviews (FR-TRN-38) are kept like conversations (D26): deleted once untouched for
-- conversations.retentionMonths (12 by default). The blocks built from them stay.
delete from app.block_interview i
where i.updated_at < now() - make_interval(months => coalesce(
    (select (value #>> '{}')::int from app.setting
     where user_id = i.user_id and key = 'conversations.retentionMonths'), 12));
