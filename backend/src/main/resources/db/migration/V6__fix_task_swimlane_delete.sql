-- La FK compuesta debe desasignar únicamente el swimlane. El tablero de la
-- tarea sigue siendo obligatorio y no debe convertirse en NULL.
ALTER TABLE task
    DROP CONSTRAINT fk_task_swimlane_same_board;

ALTER TABLE task
    ADD CONSTRAINT fk_task_swimlane_same_board
    FOREIGN KEY (swimlane_id, board_id)
    REFERENCES swimlane (id, board_id)
    ON DELETE SET NULL (swimlane_id);