-- Web sessions (SPEC §4.19, FR-WEB-02, FR-WEB-03). A session is now for the phone app or for the
-- web client. Web sessions are shorter, and one started on a shared computer keeps its cookie only
-- until the browser closes. Every token in a family carries the same values.
alter table refresh_token
    add column client text not null default 'app' check (client in ('app', 'web')),
    add column browser_session boolean not null default false;
