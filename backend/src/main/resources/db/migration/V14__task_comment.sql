-- V14__task_comment.sql
-- Hito 3, unidad 3-4 (docs/hito-3-diseno-tecnico.md §2.4 y §5): comentarios de una tarea.
--
-- Numeración: el diseño la llamaba V15; pasa a V14 porque la 3-4 se hace a la vez que la 3-2 (V13) y antes que la
-- 3-3 (responsables, ahora V15). Por eso crea aquí uq_task_id_board, que necesitan las dos tablas.
--
-- El autor apunta a app_user y no a board_member: si sale del tablero o se desactiva, sus comentarios se quedan con su
-- nombre. Los usuarios no se borran nunca, así que RESTRICT no molesta. Borrar un comentario es un DELETE de verdad, y
-- eliminar la tarea (o su columna, o el tablero) borra sus comentarios.
-- edited_at solo se pone si el texto cambia. version es la del comentario: comentar no toca la fila de la tarea.

ALTER TABLE task ADD CONSTRAINT uq_task_id_board UNIQUE (id, board_id);

CREATE TABLE task_comment (
    id         UUID        NOT NULL,
    task_id    UUID        NOT NULL,
    board_id   UUID        NOT NULL,
    author_id  UUID        NOT NULL,
    body       TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    edited_at  TIMESTAMPTZ,
    version    BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT pk_task_comment PRIMARY KEY (id),
    CONSTRAINT fk_task_comment_task FOREIGN KEY (task_id, board_id)
        REFERENCES task (id, board_id) ON DELETE CASCADE,
    CONSTRAINT fk_task_comment_author FOREIGN KEY (author_id) REFERENCES app_user (id) ON DELETE RESTRICT,
    CONSTRAINT chk_task_comment_body CHECK (btrim(body) <> '' AND char_length(body) <= 5000),
    CONSTRAINT chk_task_comment_version CHECK (version >= 0)
);

CREATE INDEX ix_task_comment_task ON task_comment (task_id, created_at DESC);
CREATE INDEX ix_task_comment_board ON task_comment (board_id);
