-- Modelo de persistencia del Hito 2a, Incremento 1.
-- Las tablas versionadas se modifican posteriormente mediante Hibernate, nunca
-- mediante actualizaciones masivas que eludan @Version.

CREATE TABLE board (
    id           UUID        NOT NULL,
    owner_id     UUID        NOT NULL,
    name         VARCHAR(255) NOT NULL,
    description  TEXT,
    archived_at  TIMESTAMPTZ,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version      BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT pk_board PRIMARY KEY (id),
    CONSTRAINT fk_board_owner FOREIGN KEY (owner_id) REFERENCES app_user (id),
    CONSTRAINT chk_board_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT chk_board_version_non_negative CHECK (version >= 0)
);

CREATE TABLE board_coordination (
    board_id   UUID        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_board_coordination PRIMARY KEY (board_id),
    CONSTRAINT fk_board_coordination_board FOREIGN KEY (board_id)
        REFERENCES board (id) ON DELETE CASCADE
);

CREATE TABLE board_member (
    board_id  UUID        NOT NULL,
    user_id   UUID        NOT NULL,
    joined_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_board_member PRIMARY KEY (board_id, user_id),
    CONSTRAINT fk_board_member_board FOREIGN KEY (board_id)
        REFERENCES board (id) ON DELETE CASCADE,
    CONSTRAINT fk_board_member_user FOREIGN KEY (user_id)
        REFERENCES app_user (id) ON DELETE RESTRICT
);

CREATE TABLE board_column (
    id          UUID        NOT NULL,
    board_id    UUID        NOT NULL,
    name        VARCHAR(255) NOT NULL,
    position    BIGINT      NOT NULL,
    wip_limit   INTEGER,
    wip_mode    VARCHAR(20) NOT NULL DEFAULT 'FLEXIBLE',
    archived_at TIMESTAMPTZ,
    version     BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT pk_board_column PRIMARY KEY (id),
    CONSTRAINT uq_board_column_id_board UNIQUE (id, board_id),
    CONSTRAINT fk_board_column_board FOREIGN KEY (board_id)
        REFERENCES board (id) ON DELETE CASCADE,
    CONSTRAINT chk_board_column_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT chk_board_column_wip_limit CHECK (wip_limit IS NULL OR wip_limit >= 0),
    CONSTRAINT chk_board_column_wip_mode CHECK (wip_mode IN ('FLEXIBLE', 'STRICT')),
    CONSTRAINT chk_board_column_version_non_negative CHECK (version >= 0)
);

CREATE TABLE swimlane (
    id       UUID        NOT NULL,
    board_id UUID        NOT NULL,
    name     VARCHAR(255) NOT NULL,
    position BIGINT      NOT NULL,
    version  BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT pk_swimlane PRIMARY KEY (id),
    CONSTRAINT uq_swimlane_id_board UNIQUE (id, board_id),
    CONSTRAINT fk_swimlane_board FOREIGN KEY (board_id)
        REFERENCES board (id) ON DELETE CASCADE,
    CONSTRAINT chk_swimlane_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT chk_swimlane_version_non_negative CHECK (version >= 0)
);

CREATE TABLE task (
    id           UUID        NOT NULL,
    board_id     UUID        NOT NULL,
    column_id    UUID        NOT NULL,
    swimlane_id  UUID,
    code         VARCHAR(64) NOT NULL,
    title        VARCHAR(255) NOT NULL,
    position     BIGINT      NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    archived_at  TIMESTAMPTZ,
    archive_origin VARCHAR(30),
    version      BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT pk_task PRIMARY KEY (id),
    CONSTRAINT fk_task_board FOREIGN KEY (board_id)
        REFERENCES board (id) ON DELETE CASCADE,
    CONSTRAINT fk_task_column_same_board FOREIGN KEY (column_id, board_id)
        REFERENCES board_column (id, board_id) ON DELETE CASCADE,
    CONSTRAINT fk_task_swimlane_same_board FOREIGN KEY (swimlane_id, board_id)
        REFERENCES swimlane (id, board_id) ON DELETE SET NULL,
    CONSTRAINT chk_task_code_not_blank CHECK (btrim(code) <> ''),
    CONSTRAINT chk_task_title_not_blank CHECK (btrim(title) <> ''),
    CONSTRAINT chk_task_archive_origin CHECK (
        (archived_at IS NULL AND archive_origin IS NULL)
        OR (archived_at IS NOT NULL AND archive_origin IN ('INDIVIDUAL', 'COLUMN'))
    ),
    CONSTRAINT chk_task_version_non_negative CHECK (version >= 0)
);

CREATE INDEX ix_board_owner ON board (owner_id);
CREATE INDEX ix_board_member_user ON board_member (user_id);
CREATE INDEX ix_board_column_board_position ON board_column (board_id, position);
CREATE INDEX ix_swimlane_board_position ON swimlane (board_id, position);
CREATE INDEX ix_task_board ON task (board_id);
CREATE INDEX ix_task_column_swimlane_position ON task (column_id, swimlane_id, position) NULLS NOT DISTINCT;
CREATE UNIQUE INDEX ux_task_active_code ON task (board_id, lower(btrim(code)))
    WHERE archived_at IS NULL;

CREATE OR REPLACE FUNCTION kanban_validate_board_owner_membership()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM board b
        WHERE b.id = CASE WHEN TG_OP = 'DELETE' THEN OLD.board_id ELSE NEW.board_id END
          AND NOT EXISTS (
              SELECT 1 FROM board_member bm
              WHERE bm.board_id = b.id AND bm.user_id = b.owner_id
          )
    ) THEN
        RAISE EXCEPTION 'Board owner must be a board member';
    END IF;
    RETURN NULL;
END;
$$;

CREATE CONSTRAINT TRIGGER trg_board_owner_member_from_board
AFTER INSERT OR UPDATE OF owner_id ON board
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW EXECUTE FUNCTION kanban_validate_board_owner_membership();

CREATE CONSTRAINT TRIGGER trg_board_owner_member_from_member
AFTER INSERT OR DELETE OR UPDATE OF board_id, user_id ON board_member
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW EXECUTE FUNCTION kanban_validate_board_owner_membership();

CREATE OR REPLACE FUNCTION kanban_validate_active_task_column()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM task t
        JOIN board_column c ON c.id = t.column_id AND c.board_id = t.board_id
        WHERE t.archived_at IS NULL AND c.archived_at IS NOT NULL
          AND (t.board_id = NEW.board_id OR t.column_id = NEW.id)
    ) THEN
        RAISE EXCEPTION 'An active task cannot belong to an archived column';
    END IF;
    RETURN NULL;
END;
$$;

CREATE CONSTRAINT TRIGGER trg_active_task_column_from_task
AFTER INSERT OR UPDATE OF board_id, column_id, archived_at ON task
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW EXECUTE FUNCTION kanban_validate_active_task_column();

CREATE CONSTRAINT TRIGGER trg_active_task_column_from_column
AFTER UPDATE OF board_id, archived_at ON board_column
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW EXECUTE FUNCTION kanban_validate_active_task_column();
