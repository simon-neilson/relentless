-- The Goals layout is the only layout now (D51), so its switch is gone from the settings catalogue.
delete from setting where key = 'ui.goalsLayout';
