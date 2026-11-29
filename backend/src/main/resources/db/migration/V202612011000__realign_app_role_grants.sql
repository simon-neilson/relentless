-- Least privilege for the app role, again (SPEC §9.3).
--
-- V1 starts the app role from nothing and grants only what the app uses. But the database's
-- default privileges (infra/neon-bootstrap.sh, docker/postgres-init/01-roles.sql) give the app
-- role select, insert, update and delete on every table the migrator creates, and the later
-- migrations only added grants on top. So every table created after V1 also let the app update
-- and delete, including the append-only ones: entity_revision, conversation_message,
-- usage_ledger, the *_version tables and user_data_key.
--
-- This starts from nothing again and grants each table exactly what its own migration meant.
-- AppRoleGrantsIntegrationTest checks the result, and fails for a new table until it's listed
-- there, so a new migration has to say what the app may do with its table. A migration that
-- creates a table should start it from nothing too:
--
--     revoke all on <table> from ${app_role};
--     grant select, insert on <table> to ${app_role};
--
-- Retention rules and account deletion don't need the app role to delete: the sweep runs as the
-- owner, and deleting app_user cascades through foreign keys, which run with the owner's rights.

revoke all on all tables in schema app from ${app_role};

-- Accounts, auth, consent, settings and audit (V1).
grant select, insert, update, delete on app_user to ${app_role};
grant select, insert, update on invite, refresh_token, consent to ${app_role};
grant select, insert, update, delete on setting to ${app_role};
grant select, insert on audit_event to ${app_role};

-- Context (V3 to V6). Versions and wrapped data keys are never changed.
grant select, insert, update, delete on context_section to ${app_role};
grant select, insert on context_section_version to ${app_role};
grant select, insert on user_data_key to ${app_role};
grant select, insert, update, delete on coverage_template, coverage_state to ${app_role};

-- Entries are soft-deleted, and revisions are never changed.
grant select, insert, update on day, changeset, measurement_type to ${app_role};
grant select, insert, update on food_entry, activity_entry, measurement to ${app_role};
grant select, insert on entity_revision, measurement_type_version to ${app_role};

-- Overrides and drafts.
grant select, insert, update on override to ${app_role};
grant select, insert, update, delete on draft, draft_item to ${app_role};

-- AI core. Messages and the usage ledger are append-only.
grant select, insert, update, delete on ai_task_setting to ${app_role};
grant select, insert, update on conversation to ${app_role};
grant select, insert on conversation_message, usage_ledger to ${app_role};

-- Calculation profile, libraries and the estimate cache.
grant select, insert, update, delete on calc_profile to ${app_role};
grant select, insert, update, delete on food_item, meal_template, activity_item, estimate_cache to ${app_role};

-- Training.
grant select, insert, update, delete on muscle_group, muscle, exercise, exercise_muscle to ${app_role};
grant select, insert, update, delete on block, session_template, template_exercise to ${app_role};
grant select, insert, update, delete on workout_session, workout_exercise, set_entry, personal_record
    to ${app_role};

-- Imports and device sync.
grant select, insert, update, delete on import_job to ${app_role};
grant select, insert, update, delete on external_ref, sleep_session, hr_daily, hr_sample to ${app_role};
grant select, insert, update, delete on health_sync_state, steps_by_hour to ${app_role};

-- Coach outputs, proposals and targets. Target versions are never changed.
grant select, insert, update, delete on coach_output, context_proposal, derived_target to ${app_role};
grant select, insert on derived_target_version to ${app_role};

-- Interviews and uploads.
grant select, insert, update, delete on interview, context_upload to ${app_role};
