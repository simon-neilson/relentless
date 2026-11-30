-- When the person removed a message whose turn got no reply, so the Log chat stops showing it
-- (SPEC §7.4 Log). Only a conversation's last turn can end without a reply: the next message
-- carries on in a new conversation.
alter table conversation add column failure_dismissed_at timestamptz;
