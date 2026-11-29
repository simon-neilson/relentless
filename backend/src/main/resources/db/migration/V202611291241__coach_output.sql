-- Coaching outputs (SPEC §4.9, §8.4): daily briefings, weekly and session reviews, answers to
-- questions and post-log feedback. The text, the question and the conversation are encrypted with
-- the user's data key (FieldCipher), since coaching can quote health and medical context (§9.2).

create table coach_output (
    id                  uuid primary key,
    user_id             uuid        not null references app_user (id) on delete cascade,
    task                text        not null
        check (task in ('briefing', 'weekly_review', 'session_review', 'ask', 'post_log_feedback')),
    status              text        not null check (status in ('GENERATING', 'READY', 'FAILED')),
    -- The days the output covers, in the user's timezone: one day for a briefing, a week for a
    -- weekly review.
    period_start        date        not null,
    period_end          date        not null check (period_end >= period_start),
    -- What it's about, where that's a thing: the gym session for a session review, or the first
    -- question of a thread for a follow-up.
    subject_id          uuid,
    -- The question asked, encrypted; empty for other tasks.
    question            text        not null default '',
    body_md             text        not null default '',
    -- The figures the text cites (FR-COACH-06), alerts (FR-COACH-08) and anything the coach
    -- proposed (FR-CTX-06, FR-CTX-08): ids and numbers only, no free text from context.
    stats_refs          jsonb       not null default '[]',
    alerts              jsonb       not null default '[]',
    proposals           jsonb       not null default '[]',
    -- Figures still uncited after the coach was asked to fix them.
    uncited_figures     jsonb       not null default '[]',
    -- Every message exactly as sent and returned, for follow-ups (§6.5); encrypted.
    transcript          text,
    model               text,
    prompt_version      integer     not null,
    failure             text check (failure in ('REFUSED', 'TIMEOUT', 'TRUNCATED', 'TOO_MANY_STEPS', 'UNAVAILABLE',
                                                'FAILED')),
    started_at          timestamptz not null,
    finished_at         timestamptz,
    created_at          timestamptz not null default now(),
    updated_at          timestamptz not null default now()
);

create index coach_output_user_task_period on coach_output (user_id, task, period_start desc, started_at desc);

-- One output of a kind is written at a time: a second request for today's briefing while the first
-- is still being written is refused rather than paid for twice.
create unique index coach_output_one_generating on coach_output
    (user_id, task, period_start, coalesce(subject_id, '00000000-0000-0000-0000-000000000000'::uuid))
    where status = 'GENERATING';

alter table coach_output enable row level security;
create policy coach_output_own_rows on coach_output
    using (user_id = current_app_user_id())
    with check (user_id = current_app_user_id());

revoke all on coach_output from ${app_role};
grant select, insert, update, delete on coach_output to ${app_role};
