-- Reevalúa ambos tableros cuando se modifica una pertenencia, incluido el
-- antiguo, para no dejar un propietario sin miembro tras un cambio de FK.
CREATE OR REPLACE FUNCTION kanban_validate_board_owner_membership()
RETURNS trigger
LANGUAGE plpgsql
AS $$
DECLARE
    affected_board UUID;
BEGIN
    IF TG_TABLE_NAME = 'board' THEN
        IF EXISTS (
            SELECT 1 FROM board b
            WHERE b.id = NEW.id
              AND NOT EXISTS (
                  SELECT 1 FROM board_member bm
                  WHERE bm.board_id = b.id AND bm.user_id = b.owner_id
              )
        ) THEN
            RAISE EXCEPTION 'Board owner must be a board member';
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
        IF EXISTS (
            SELECT 1 FROM board b
            WHERE b.id = affected_board
              AND NOT EXISTS (
                  SELECT 1 FROM board_member bm
                  WHERE bm.board_id = b.id AND bm.user_id = b.owner_id
              )
        ) THEN
            RAISE EXCEPTION 'Board owner must be a board member';
        END IF;
    END LOOP;
    RETURN NULL;
END;
$$;