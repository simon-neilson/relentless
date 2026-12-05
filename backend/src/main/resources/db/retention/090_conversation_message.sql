-- Conversations past conversations.retentionMonths (12 by default, SPEC §9.5) are archived as the
-- person read them by the app, which needs their key (D68). The messages behind an archived
-- conversation, with the tool calls and thinking in them, then go here.
delete from app.conversation_message m
using app.conversation c
where c.id = m.conversation_id
  and c.archived_at is not null;
