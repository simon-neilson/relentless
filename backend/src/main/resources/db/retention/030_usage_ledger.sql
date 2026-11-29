-- Usage ledger: kept for 24 months (SPEC §9.5).
delete from app.usage_ledger where at < now() - interval '24 months';
