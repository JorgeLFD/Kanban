-- Hito 2b, unidad 2b-1 (diseño técnico §2): permisos por miembro de tablero.
--
-- Doce permisos booleanos y una versión para el bloqueo optimista. Una fila sin
-- permisos es un Lector. El perfil no se guarda: se deduce de los permisos.

ALTER TABLE board_member
    ADD COLUMN perm_task_edit          BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN perm_task_move          BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN perm_task_archive       BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN perm_task_delete        BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN perm_column_manage      BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN perm_column_delete      BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN perm_swimlane_manage    BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN perm_swimlane_delete    BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN perm_board_edit         BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN perm_board_archive      BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN perm_members_manage     BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN perm_permissions_manage BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN version                 BIGINT  NOT NULL DEFAULT 0,
    ADD CONSTRAINT chk_board_member_version_non_negative CHECK (version >= 0);

-- Tableros existentes: su única fila es la del propietario, que conserva todo.
-- No se insertan filas nuevas (criterio 12).
UPDATE board_member bm
   SET perm_task_edit          = TRUE,
       perm_task_move          = TRUE,
       perm_task_archive       = TRUE,
       perm_task_delete        = TRUE,
       perm_column_manage      = TRUE,
       perm_column_delete      = TRUE,
       perm_swimlane_manage    = TRUE,
       perm_swimlane_delete    = TRUE,
       perm_board_edit         = TRUE,
       perm_board_archive      = TRUE,
       perm_members_manage     = TRUE,
       perm_permissions_manage = TRUE
  FROM board b
 WHERE b.id = bm.board_id
   AND b.owner_id = bm.user_id;

-- Condición del propietario: es miembro y tiene los 12 permisos.
-- Devuelve TRUE también si el tablero ya no existe (borrado en cascada).
CREATE OR REPLACE FUNCTION kanban_board_owner_ok(p_board UUID)
RETURNS boolean
LANGUAGE sql
STABLE
AS $$
    SELECT NOT EXISTS (
        SELECT 1 FROM board b
        WHERE b.id = p_board
          AND NOT EXISTS (
              SELECT 1 FROM board_member bm
              WHERE bm.board_id = b.id
                AND bm.user_id = b.owner_id
                AND bm.perm_task_edit
                AND bm.perm_task_move
                AND bm.perm_task_archive
                AND bm.perm_task_delete
                AND bm.perm_column_manage
                AND bm.perm_column_delete
                AND bm.perm_swimlane_manage
                AND bm.perm_swimlane_delete
                AND bm.perm_board_edit
                AND bm.perm_board_archive
                AND bm.perm_members_manage
                AND bm.perm_permissions_manage))
$$;

-- Misma estructura que V7: en un UPDATE de board_member se revisan el tablero
-- nuevo y el antiguo.
CREATE OR REPLACE FUNCTION kanban_validate_board_owner_membership()
RETURNS trigger
LANGUAGE plpgsql
AS $$
DECLARE
    affected_board UUID;
BEGIN
    IF TG_TABLE_NAME = 'board' THEN
        IF NOT kanban_board_owner_ok(NEW.id) THEN
            RAISE EXCEPTION 'Board owner must be a board member with every permission';
        END IF;
        RETURN NULL;
    END IF;

    FOR affected_board IN
        SELECT DISTINCT board_id
        FROM (VALUES
            (CASE WHEN TG_OP = 'DELETE' THEN OLD.board_id ELSE NEW.board_id END),
            (CASE WHEN TG_OP = 'UPDATE' THEN OLD.board_id ELSE NULL END)
        ) AS ids(board_id)
        WHERE board_id IS NOT NULL
    LOOP
        IF NOT kanban_board_owner_ok(affected_board) THEN
            RAISE EXCEPTION 'Board owner must be a board member with every permission';
        END IF;
    END LOOP;
    RETURN NULL;
END;
$$;

-- El trigger de board_member vigila ahora cualquier UPDATE, también los de permisos.
DROP TRIGGER trg_board_owner_member_from_member ON board_member;
CREATE CONSTRAINT TRIGGER trg_board_owner_member_from_member
AFTER INSERT OR DELETE OR UPDATE ON board_member
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW EXECUTE FUNCTION kanban_validate_board_owner_membership();
