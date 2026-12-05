-- Something's off screenshots: erased 30 days after the note was sent (SPEC FR-ADM-16, §9.5). The
-- note itself, and its words, stay until the account goes.
update app.feedback_note
set screenshot = null, screenshot_ref = null
where screenshot is not null
  and at < now() - interval '30 days';
