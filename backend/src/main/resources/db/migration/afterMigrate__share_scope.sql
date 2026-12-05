-- After every migration: a table with row-level security that has no share_scope policy yet gets
-- one, which shows nothing while a manager's read is bound to a share (FR-SHR-07, D74). See
-- V202612052030__share_scope.sql.
select ensure_share_scope();
