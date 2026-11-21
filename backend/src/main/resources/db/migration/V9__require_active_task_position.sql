ALTER TABLE task
    ADD CONSTRAINT chk_task_active_position_not_null
    CHECK (archived_at IS NOT NULL OR position IS NOT NULL);