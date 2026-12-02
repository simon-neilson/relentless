-- Usage counts: kept for 24 months, like the usage ledger (SPEC §9.5).
delete from app.usage_day where day < (now() - interval '24 months')::date;
