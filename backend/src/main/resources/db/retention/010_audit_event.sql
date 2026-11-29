-- Audit log: kept for 24 months (SPEC §9.5).
delete from app.audit_event where at < now() - interval '24 months';
