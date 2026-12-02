-- Coach suggestions on a Show the working sheet (FR-TRD-10). One row per figure: the suggestions
-- written for the figure's working as it stood (input_hash), kept until the figure's data or
-- settings change, with the ones the user put off with "Not now".

create table working_suggestion (
    user_id    uuid        not null references app_user (id) on delete cascade,
    figure     text        not null check (length(figure) between 1 and 80),
    input_hash text        not null check (length(input_hash) between 1 and 128),
    body       jsonb       not null,
    dismissed  jsonb       not null default '[]',
    model      text,
    created_at timestamptz not null default now(),
    primary key (user_id, figure)
);

alter table working_suggestion enable row level security;
create policy working_suggestion_own_rows on working_suggestion
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

grant select, insert, update, delete on working_suggestion to ${app_role};
