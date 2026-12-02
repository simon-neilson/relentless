-- Signed-in devices (FR-WEB-04): what each session signed in from, such as "Chrome on macOS",
-- worked out from the browser's User-Agent at sign-in and carried by every token in the family.
-- Null for the phone app, which is named by its client instead. Nothing else from the User-Agent
-- is kept.
alter table refresh_token add column client_label text;
