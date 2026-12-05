-- A coaching output's question, text and transcript were stored as text: "v1." then Base64 of the
-- nonce and ciphertext, a third larger than the bytes themselves. They become bytea in the binary
-- form other encrypted values use (format byte 1, nonce, ciphertext), and new long ones are
-- compressed before they're encrypted (format byte 2, D68). The ciphertext is unchanged, so nothing
-- is decrypted here. An empty question or text stays empty.

do $$
begin
    if exists (select from coach_output
               where (question <> '' and question not like 'v1.%')
                  or (body_md <> '' and body_md not like 'v1.%')
                  or (transcript is not null and transcript not like 'v1.%')) then
        raise exception 'coach_output holds a value that is not in the v1 encrypted format';
    end if;
end $$;

alter table coach_output
    alter column question drop default,
    alter column body_md drop default;

alter table coach_output
    alter column question type bytea using
        case when question = '' then '\x'::bytea else '\x01'::bytea || decode(substr(question, 4), 'base64') end,
    alter column body_md type bytea using
        case when body_md = '' then '\x'::bytea else '\x01'::bytea || decode(substr(body_md, 4), 'base64') end,
    alter column transcript type bytea using
        case when transcript is null then null else '\x01'::bytea || decode(substr(transcript, 4), 'base64') end;

alter table coach_output
    alter column question set default '\x'::bytea,
    alter column body_md set default '\x'::bytea;
