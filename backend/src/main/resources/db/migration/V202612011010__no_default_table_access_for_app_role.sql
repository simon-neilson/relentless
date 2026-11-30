-- New tables give the app role nothing by default (SPEC §9.3).
--
-- infra/neon-bootstrap.sh used to set default privileges that gave the app role select, insert,
-- update and delete on every table the migrator creates, so a migration that forgot to narrow
-- them left append-only tables writable (V202612011000). From here, a new table is unreachable
-- by the app until its migration grants what the app uses, so a mistake fails closed.
--
-- Flyway runs as the owner of the app schema, so this changes the owner's own defaults. Sequence
-- defaults are left as they are.

alter default privileges in schema app revoke all on tables from ${app_role};
