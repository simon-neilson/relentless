-- A screen a category's page shows above its sessions (FR-MON-13): money shows the Money screen.
-- Set by the starter that has it, never by a name, so a renamed category keeps it.
alter table session_category
    add column panel text check (panel in ('money'));
