-- Local and test database setup. Mirrors infra/neon-bootstrap.sh so that row-level
-- security behaves locally exactly as it does on Neon:
--   relentless_owner  owns the schema and tables; Flyway migrates as this role
--   relentless_app    the restricted role the API runs as; it never bypasses RLS
-- The passwords are for the local Docker database only.

create role relentless_owner login password 'relentless_owner';
create role relentless_app login password 'relentless_app' noinherit;
create database relentless owner relentless_owner;

\connect relentless

revoke all on database relentless from public;
grant connect on database relentless to relentless_app;
revoke create on schema public from public;

set role relentless_owner;
create schema app authorization relentless_owner;
grant usage on schema app to relentless_app;
alter default privileges for role relentless_owner in schema app
    grant select, insert, update, delete on tables to relentless_app;
alter default privileges for role relentless_owner in schema app
    grant usage, select on sequences to relentless_app;
reset role;

alter role relentless_app set search_path = app;
