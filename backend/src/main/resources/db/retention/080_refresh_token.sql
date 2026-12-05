-- Sign-in tokens: every renewal adds a row and revokes the one before it, so a phone in daily use
-- leaves a dozen rows a day. A replaced token is kept for 90 days, long enough for a stolen copy
-- to be caught when it's used again (the whole session is then ended); an expired one for 30 days.
-- The session's live token is never touched: it is neither revoked nor expired.
delete from app.refresh_token t
where (t.revoked_at is not null and t.revoked_at < now() - interval '90 days')
   or t.expires_at < now() - interval '30 days';
