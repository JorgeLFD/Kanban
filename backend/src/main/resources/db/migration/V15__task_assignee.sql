-- V15__task_assignee.sql
-- Hito 3, unidad 3-3 (docs/hito-3-diseno-tecnico.md §2.3): responsables de una tarea.
--
-- Numeración: el diseño la llamaba V14; pasa a V15 porque la 3-4 (comentarios, V14) se hizo antes. La restricción
-- uq_task_id_board, que necesita la clave ajena a task, ya la crea V14.
--
-- La clave ajena a board_member hace el trabajo de la especificación §8: solo se puede asignar a un miembro, y al
-- retirar a alguien o al salir él, la base borra sola sus asignaciones de todas las tareas de ese tablero, también de
-- las archivadas, en la misma transacción que la retirada. Eliminar la tarea borra sus asignaciones.
-- Sin versión: los responsables son un conjunto y se añaden o quitan de uno en uno (diseño §3).

CREATE TABLE task_assignee (
    task_id     UUID        NOT NULL,
    board_id    UUID        NOT NULL,
    user_id     UUID        NOT NULL,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT pk_task_assignee PRIMARY KEY (task_id, user_id),
    CONSTRAINT fk_task_assignee_task FOREIGN KEY (task_id, board_id)
        REFERENCES task (id, board_id) ON DELETE CASCADE,
    CONSTRAINT fk_task_assignee_member FOREIGN KEY (board_id, user_id)
        REFERENCES board_member (board_id, user_id) ON DELETE CASCADE
);

CREATE INDEX ix_task_assignee_board ON task_assignee (board_id);
