-- The accounts whose waiting values the server can encrypt without the person (SPEC FR-KEY-14):
-- those in Standard custody, which have a KMS copy of their data key. At start, SealingBackfill
-- encrypts their values, so someone who doesn't come back isn't left waiting. Private accounts
-- encrypt everything before they go Private. It returns ids only, like the sign-in lookups (V2).

create function sealing_standard_accounts() returns setof uuid
    language sql
    stable
    security definer
    set search_path = app, pg_temp
as
$$
select user_id from data_key_copy where kind = 'KMS' order by user_id
$$;

revoke all on function sealing_standard_accounts() from public;
grant execute on function sealing_standard_accounts() to ${app_role};
