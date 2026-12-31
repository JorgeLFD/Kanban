-- V13__task_priority_deadline.sql
-- Hito 3, unidad 3-2 (docs/hito-3-diseno-tecnico.md §2.2 y §3): prioridad y fecha límite de la tarea.
--
-- priority es obligatoria; el DEFAULT deja todas las tareas existentes en «media» (criterio 4) sin un UPDATE aparte.
-- Fecha sin hora: due_date (un día del calendario, sin zona horaria: vence al terminar ese día en el ordenador de quien
-- mira). Fecha con hora: due_at (un instante; cada uno lo ve en su hora). Nunca las dos.
-- due_note solo existe con fecha. deadline_version es la versión de la fecha límite (fecha, hora y nota son un mismo
-- dato, §3.1): la sube elegir la fecha o quitarla, y la comprueba guardar la nota.

ALTER TABLE task
    ADD COLUMN priority         VARCHAR(10) NOT NULL DEFAULT 'MEDIUM',
    ADD COLUMN due_date         DATE,
    ADD COLUMN due_at           TIMESTAMPTZ,
    ADD COLUMN due_note         VARCHAR(100),
    ADD COLUMN deadline_version BIGINT NOT NULL DEFAULT 0,
    ADD CONSTRAINT chk_task_priority CHECK (priority IN ('LOW','MEDIUM','HIGH','URGENT')),
    ADD CONSTRAINT chk_task_due_one CHECK (due_date IS NULL OR due_at IS NULL),
    ADD CONSTRAINT chk_task_due_note CHECK (due_note IS NULL OR due_date IS NOT NULL OR due_at IS NOT NULL),
    ADD CONSTRAINT chk_task_deadline_version CHECK (deadline_version >= 0);
