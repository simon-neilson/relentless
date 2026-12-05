-- A conversation past conversations.retentionMonths is kept as the person read it, sealed with
-- their own data key (SPEC §9.5, D68): bytea starting 1 or 2, as every sealed value. The app writes
-- it on a request of theirs; the nightly sweep then deletes the conversation's messages, which the
-- app can't (db/retention/090_conversation_message.sql).
alter table conversation
    add column archive     bytea,
    add column archived_at timestamptz;
