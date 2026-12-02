-- Ask about this figure (FR-TRD-11): answers about one Show the working figure are coaching
-- outputs of their own task, working_ask.

alter table coach_output drop constraint coach_output_task_check;
alter table coach_output add constraint coach_output_task_check
    check (task in ('briefing', 'weekly_review', 'session_review', 'ask', 'post_log_feedback', 'working_ask'));
