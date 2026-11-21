-- La posición activa solo existe mientras la tarea está activa. La posición
-- lógica histórica de una tarea archivada se conserva separadamente.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM task
        WHERE archived_at IS NULL
        GROUP BY column_id, swimlane_id, position
        HAVING COUNT(*) > 1
    ) THEN
        RAISE EXCEPTION
            'Cannot create ux_task_active_position: duplicate active task positions exist';
    END IF;
END;
$$;

ALTER TABLE task
    ALTER COLUMN position DROP NOT NULL;

ALTER TABLE task
    ADD COLUMN archived_position BIGINT;

CREATE UNIQUE INDEX ux_task_active_position
    ON task (column_id, swimlane_id, position) NULLS NOT DISTINCT
    WHERE archived_at IS NULL;